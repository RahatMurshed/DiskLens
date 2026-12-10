package service;

import model.FileLeaf;
import model.FileNode;
import model.FolderComposite;
import service.DuplicateHunterWorker.DuplicateEntry;
import util.DiskUtils;

import javax.swing.SwingWorker;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

public class DiskScannerWorker extends SwingWorker<DiskScannerWorker.ScanResult, DiskScannerWorker.ScanProgress> {

    public static class ScanResult {
        public final FolderComposite rootFolder;
        public final List<DuplicateEntry> duplicates;

        public ScanResult(FolderComposite rootFolder, List<DuplicateEntry> duplicates) {
            this.rootFolder = rootFolder;
            this.duplicates = duplicates;
        }
    }

    public static class ScanProgress {
        public final int filesCount;
        public final long scannedBytes;
        public final int hashedCount;
        public final int percent;
        public final String currentPath;
        public final boolean finalizing;

        public ScanProgress(int filesCount, long scannedBytes, int hashedCount, int percent, String currentPath, boolean finalizing) {
            this.filesCount = filesCount;
            this.scannedBytes = scannedBytes;
            this.hashedCount = hashedCount;
            this.percent = percent;
            this.currentPath = currentPath;
            this.finalizing = finalizing;
        }
    }

    private static final Set<String> ALWAYS_SKIP = Set.of(
            "$recycle.bin", "system volume information", "$windows.~bt", "recovery", "winsxs"
    );

    private static final Set<String> FAST_CACHE_SKIP = Set.of(
            "servicing", "installer", "assembly", "driverstore", "package cache",
            "appdata", "node_modules", ".git", ".gradle", ".vscode", ".cache",
            ".bun", ".claude", ".kiro", ".agents", ".gemini", ".codex", ".factory"
    );

    private final List<Path> roots;
    private final String title;
    private final long expectedBytes;
    private final boolean fastMode;
    private final boolean rootDriveScan;
    private final Consumer<ScanProgress> onProgress;
    private volatile boolean stopRequested = false;

    private final AtomicInteger scannedFiles = new AtomicInteger(0);
    private final AtomicLong scannedBytes = new AtomicLong(0);
    private final AtomicInteger hashedCount = new AtomicInteger(0);
    private final AtomicInteger skippedFolders = new AtomicInteger(0);
    private final AtomicLong lastPublishTime = new AtomicLong(0);

    // Concurrent Producer-Consumer Duplicate Pipeline state
    private final ConcurrentHashMap<Long, List<FileLeaf>> sizeBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, List<FileLeaf>> quickBuckets = new ConcurrentHashMap<>();
    private ExecutorService hashPool;
    private Phaser hashPhaser;
    private long minDuplicateSize = 1;

    public DiskScannerWorker(Path rootPath, long expectedBytes, boolean fastMode, Consumer<ScanProgress> onProgress) {
        this.roots = Collections.singletonList(rootPath);
        this.title = rootPath.getFileName() != null
                ? rootPath.getFileName().toString()
                : rootPath.toString();
        this.expectedBytes = expectedBytes;
        this.fastMode = fastMode;
        this.rootDriveScan = (rootPath.getParent() == null);
        this.onProgress = onProgress;
    }

    public DiskScannerWorker(List<Path> drivePaths, String title, long expectedBytes, boolean fastMode, Consumer<ScanProgress> onProgress) {
        this.roots = drivePaths;
        this.title = title;
        this.expectedBytes = expectedBytes;
        this.fastMode = fastMode;
        this.rootDriveScan = true;
        this.onProgress = onProgress;
    }

    public void requestStop() {
        stopRequested = true;
    }

    @Override
    protected ScanResult doInBackground() {
        this.minDuplicateSize = (rootDriveScan && fastMode) ? 262144L : 1L;
        ForkJoinPool scanPool = new ForkJoinPool(16);
        Phaser scanPhaser = new Phaser(1);
        this.hashPool = Executors.newFixedThreadPool(8);
        this.hashPhaser = new Phaser(1);

        FolderComposite root;
        if (roots.size() == 1) {
            Path single = roots.get(0);
            root = new FolderComposite(title, single, null);
            scanWithParallelSplit(single, root, 0, scanPool, scanPhaser);
        } else {
            root = new FolderComposite(title, Path.of("This PC"), null);
            for (Path drive : roots) {
                if (stopRequested || isCancelled()) break;
                FolderComposite driveNode = new FolderComposite(drive.toString(), drive, root);
                root.addChildDirect(driveNode);
                scanPhaser.register();
                scanPool.execute(() -> {
                    try {
                        scanWithParallelSplit(drive, driveNode, 0, scanPool, scanPhaser);
                    } finally {
                        scanPhaser.arriveAndDeregister();
                    }
                });
            }
        }

        // Wait for directory scan, then finish concurrent quick-hashes & final SHA-256 verification
        scanPhaser.arriveAndAwaitAdvance();
        scanPool.shutdown();

        publish(new ScanProgress(scannedFiles.get(), scannedBytes.get(), hashedCount.get(),
                58, "Verifying potential duplicates (SHA-256)...", true));

        hashPhaser.arriveAndAwaitAdvance();

        List<FileLeaf> shaCandidates = new ArrayList<>();
        for (List<FileLeaf> qGroup : quickBuckets.values()) {
            if (qGroup.size() > 1) {
                shaCandidates.addAll(qGroup);
            }
        }

        List<DuplicateEntry> duplicates = new ArrayList<>();
        if (!stopRequested && !isCancelled() && !shaCandidates.isEmpty()) {
            duplicates = DuplicateHunterWorker.verifySha256Parallel(
                    shaCandidates,
                    hashPool,
                    (done, total, name) -> {
                        int hc = hashedCount.incrementAndGet();
                        int pct = 60 + (total > 0 ? (int) ((done * 39L) / total) : 39);
                        publish(new ScanProgress(scannedFiles.get(), scannedBytes.get(),
                                hc, Math.min(99, pct), "SHA-256 (" + done + "/" + total + "): " + name, true));
                    },
                    () -> stopRequested || isCancelled()
            );
        }
        hashPool.shutdown();

        root.finalizeTotals();
        publish(new ScanProgress(scannedFiles.get(), scannedBytes.get(), hashedCount.get(), 100, "Ready", true));
        return new ScanResult(root, duplicates);
    }

    private void scanWithParallelSplit(Path dir, FolderComposite parentNode, int depth,
                                       ForkJoinPool scanPool, Phaser scanPhaser) {
        if (stopRequested || isCancelled()) return;

        if (depth >= 3) {
            walkSubtreeFast(dir, parentNode);
            return;
        }

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path entry : stream) {
                if (stopRequested || isCancelled()) return;
                String name = entry.getFileName() != null ? entry.getFileName().toString() : entry.toString();
                if (shouldSkipDir(name)) continue;

                try {
                    BasicFileAttributes attrs = Files.readAttributes(entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    if (attrs.isSymbolicLink() || attrs.isOther()) continue;

                    if (attrs.isDirectory()) {
                        FolderComposite sub = new FolderComposite(name, entry, parentNode);
                        parentNode.addChildDirect(sub);
                        scanPhaser.register();
                        scanPool.execute(() -> {
                            try {
                                scanWithParallelSplit(entry, sub, depth + 1, scanPool, scanPhaser);
                            } finally {
                                scanPhaser.arriveAndDeregister();
                            }
                        });
                    } else if (attrs.isRegularFile()) {
                        recordFile(name, entry, parentNode, attrs.size());
                    }
                } catch (IOException | SecurityException e) {
                    skippedFolders.incrementAndGet();
                }
            }
        } catch (IOException | SecurityException e) {
            skippedFolders.incrementAndGet();
        }
    }

    private void walkSubtreeFast(Path start, FolderComposite startNode) {
        Map<Path, FolderComposite> dirMap = new HashMap<>();
        dirMap.put(start, startNode);

        try {
            Files.walkFileTree(start, EnumSet.noneOf(FileVisitOption.class), Integer.MAX_VALUE, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (stopRequested || isCancelled()) return FileVisitResult.TERMINATE;
                    if (attrs.isSymbolicLink() || attrs.isOther()) return FileVisitResult.SKIP_SUBTREE;

                    if (!dir.equals(start)) {
                        String name = dir.getFileName() != null ? dir.getFileName().toString() : dir.toString();
                        if (shouldSkipDir(name)) return FileVisitResult.SKIP_SUBTREE;

                        FolderComposite parent = dirMap.get(dir.getParent());
                        if (parent == null) parent = startNode;
                        FolderComposite sub = new FolderComposite(name, dir, parent);
                        parent.addChildDirect(sub);
                        dirMap.put(dir, sub);
                        maybePublish(dir.toString());
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (stopRequested || isCancelled()) return FileVisitResult.TERMINATE;
                    if (attrs.isRegularFile()) {
                        FolderComposite parent = dirMap.get(file.getParent());
                        if (parent == null) parent = startNode;
                        String name = file.getFileName() != null ? file.getFileName().toString() : file.toString();
                        recordFile(name, file, parent, attrs.size());
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exc) {
                    skippedFolders.incrementAndGet();
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException | SecurityException e) {
            skippedFolders.incrementAndGet();
        }
    }

    private void recordFile(String name, Path path, FolderComposite parentNode, long size) {
        FileNode.FileCategory cat = DiskUtils.detectCategory(name);
        FileLeaf leaf = new FileLeaf(name, path, parentNode, size, cat);
        parentNode.addChildDirect(leaf);

        int count = scannedFiles.incrementAndGet();
        scannedBytes.addAndGet(size);

        // Stream eligible files immediately into the concurrent duplicate hash pipeline
        if (size >= minDuplicateSize && (!rootDriveScan || !DuplicateHunterWorker.isExcludedFromDuplicates(path))) {
            List<FileLeaf> bucket = sizeBuckets.computeIfAbsent(size, k -> Collections.synchronizedList(new ArrayList<>()));
            FileLeaf deferredFirst = null;
            boolean submitCurrent = false;
            synchronized (bucket) {
                bucket.add(leaf);
                if (bucket.size() == 2) {
                    deferredFirst = bucket.get(0);
                    submitCurrent = true;
                } else if (bucket.size() > 2) {
                    submitCurrent = true;
                }
            }
            if (deferredFirst != null) dispatchQuickHash(deferredFirst);
            if (submitCurrent) dispatchQuickHash(leaf);
        }

        if (count % 120 == 0) {
            maybePublish(path.getParent() != null ? path.getParent().toString() : path.toString());
        }
    }

    private void dispatchQuickHash(FileLeaf file) {
        if (stopRequested || isCancelled()) return;
        hashPhaser.register();
        hashPool.execute(() -> {
            try {
                if (stopRequested || isCancelled() || DuplicateHunterWorker.isCloudPlaceholder(file.getPath())) return;
                String qKey = file.getSize() + ":" + DuplicateHunterWorker.computeQuickHash(file.getPath(), file.getSize());
                quickBuckets.computeIfAbsent(qKey, k -> Collections.synchronizedList(new ArrayList<>())).add(file);
                hashedCount.incrementAndGet();
            } catch (Exception ignored) {
            } finally {
                hashPhaser.arriveAndDeregister();
            }
        });
    }

    private boolean shouldSkipDir(String name) {
        String lower = name.toLowerCase();
        if (ALWAYS_SKIP.contains(lower)) return true;
        return fastMode && rootDriveScan && FAST_CACHE_SKIP.contains(lower);
    }

    private void maybePublish(String pathText) {
        long now = System.currentTimeMillis();
        long prev = lastPublishTime.get();
        if (now - prev > 70 && lastPublishTime.compareAndSet(prev, now)) {
            int pct = -1;
            if (expectedBytes > 0) {
                long target = fastMode ? Math.max(1, (long) (expectedBytes * 0.55)) : expectedBytes;
                pct = (int) Math.min(55, (scannedBytes.get() * 55L) / target);
            }
            publish(new ScanProgress(scannedFiles.get(), scannedBytes.get(), hashedCount.get(), pct, pathText, false));
        }
    }

    @Override
    protected void process(List<ScanProgress> chunks) {
        if (onProgress != null && !chunks.isEmpty()) {
            onProgress.accept(chunks.get(chunks.size() - 1));
        }
    }

    public int getScannedFiles() {
        return scannedFiles.get();
    }

    public int getSkippedFolders() {
        return skippedFolders.get();
    }

    public boolean wasStoppedEarly() {
        return stopRequested;
    }
}
