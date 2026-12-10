package service;

import model.FileLeaf;
import model.FileNode;
import model.FolderComposite;

import javax.swing.SwingWorker;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public class DuplicateHunterWorker extends SwingWorker<List<DuplicateHunterWorker.DuplicateEntry>, DuplicateHunterWorker.DuplicateProgress> {

    public static class DuplicateProgress {
        public final int stageIndex;
        public final int percent;
        public final int checked;
        public final int total;
        public final String currentFile;

        public DuplicateProgress(int stageIndex, int percent, int checked, int total, String currentFile) {
            this.stageIndex = stageIndex;
            this.percent = percent;
            this.checked = checked;
            this.total = total;
            this.currentFile = currentFile;
        }
    }

    public static class DuplicateEntry {
        private final int groupId;
        private final String fileName;
        private final Path path;
        private final long size;
        private final String hash;

        public DuplicateEntry(int groupId, String fileName, Path path, long size, String hash) {
            this.groupId = groupId;
            this.fileName = fileName;
            this.path = path;
            this.size = size;
            this.hash = hash;
        }

        public int getGroupId() { return groupId; }
        public String getFileName() { return fileName; }
        public Path getPath() { return path; }
        public long getSize() { return size; }
        public String getHash() { return hash; }
    }

    private final FolderComposite rootFolder;
    private final Consumer<DuplicateProgress> onProgress;

    public DuplicateHunterWorker(FolderComposite rootFolder, Consumer<DuplicateProgress> onProgress) {
        this.rootFolder = rootFolder;
        this.onProgress = onProgress;
    }

    @Override
    protected List<DuplicateEntry> doInBackground() {
        List<FileLeaf> allFiles = new ArrayList<>();
        collectFiles(rootFolder, allFiles);
        publish(new DuplicateProgress(0, 10, 0, allFiles.size(), "Grouping " + allFiles.size() + " files..."));

        Map<Long, List<FileLeaf>> sizeGroups = new HashMap<>();
        for (FileLeaf file : allFiles) {
            if (file.getSize() > 0) {
                sizeGroups.computeIfAbsent(file.getSize(), k -> new ArrayList<>()).add(file);
            }
        }

        List<FileLeaf> sizeCandidates = new ArrayList<>();
        for (List<FileLeaf> group : sizeGroups.values()) {
            if (group.size() > 1) sizeCandidates.addAll(group);
        }

        if (sizeCandidates.isEmpty()) {
            publish(new DuplicateProgress(2, 100, 0, 0, "Done"));
            return new ArrayList<>();
        }

        // Parallel Stage 2 (8KB quick hash) + Stage 3 (Full SHA-256)
        int threads = Math.min(8, Math.max(2, Runtime.getRuntime().availableProcessors()));
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        Map<String, List<FileLeaf>> quickGroups = new ConcurrentHashMap<>();
        AtomicInteger doneQuick = new AtomicInteger(0);
        int totalQuick = sizeCandidates.size();

        List<Future<?>> quickTasks = new ArrayList<>();
        for (FileLeaf file : sizeCandidates) {
            quickTasks.add(pool.submit(() -> {
                if (isCancelled() || isCloudPlaceholder(file.getPath())) return;
                try {
                    String qKey = file.getSize() + ":" + computeQuickHash(file.getPath(), file.getSize());
                    quickGroups.computeIfAbsent(qKey, k -> Collections.synchronizedList(new ArrayList<>())).add(file);
                } catch (IOException | NoSuchAlgorithmException ignored) {
                }
                int c = doneQuick.incrementAndGet();
                if (c % 25 == 0 || c == totalQuick) {
                    int pct = 10 + (int) ((c * 35L) / totalQuick);
                    publish(new DuplicateProgress(1, pct, c, totalQuick, file.getName()));
                }
            }));
        }
        for (Future<?> f : quickTasks) {
            try { f.get(); } catch (Exception ignored) {}
        }

        List<FileLeaf> shaCandidates = new ArrayList<>();
        for (List<FileLeaf> g : quickGroups.values()) {
            if (g.size() > 1) shaCandidates.addAll(g);
        }

        List<DuplicateEntry> results = verifySha256Parallel(shaCandidates, pool, (done, total, name) -> {
            int pct = 45 + (total > 0 ? (int) ((done * 55L) / total) : 55);
            publish(new DuplicateProgress(2, Math.min(99, pct), done, total, name));
        }, this::isCancelled);

        pool.shutdown();
        publish(new DuplicateProgress(2, 100, shaCandidates.size(), shaCandidates.size(), "Complete"));
        return results;
    }

    public interface ShaProgressCallback {
        void onStep(int done, int total, String fileName);
    }

    public static List<DuplicateEntry> verifySha256Parallel(List<FileLeaf> shaCandidates, ExecutorService pool,
                                                            ShaProgressCallback cb, java.util.function.BooleanSupplier cancelled) {
        if (shaCandidates.isEmpty()) {
            return new ArrayList<>();
        }
        Map<String, List<FileLeaf>> hashGroups = new ConcurrentHashMap<>();
        AtomicInteger doneCount = new AtomicInteger(0);
        int totalSha = shaCandidates.size();

        List<Future<?>> tasks = new ArrayList<>();
        for (FileLeaf file : shaCandidates) {
            tasks.add(pool.submit(() -> {
                if (cancelled != null && cancelled.getAsBoolean()) return;
                try {
                    String hash = computeFullSha256(file.getPath());
                    String key = file.getSize() + ":" + hash;
                    hashGroups.computeIfAbsent(key, k -> Collections.synchronizedList(new ArrayList<>())).add(file);
                } catch (IOException | NoSuchAlgorithmException ignored) {
                }
                int completed = doneCount.incrementAndGet();
                if (cb != null) {
                    cb.onStep(completed, totalSha, file.getName());
                }
            }));
        }
        for (Future<?> t : tasks) {
            try { t.get(); } catch (Exception ignored) {}
        }

        List<DuplicateEntry> results = new ArrayList<>();
        int groupNum = 1;
        for (Map.Entry<String, List<FileLeaf>> entry : hashGroups.entrySet()) {
            List<FileLeaf> dupes = entry.getValue();
            if (dupes.size() > 1) {
                String hashOnly = entry.getKey().substring(entry.getKey().indexOf(':') + 1);
                for (FileLeaf leaf : dupes) {
                    results.add(new DuplicateEntry(groupNum, leaf.getName(), leaf.getPath(), leaf.getSize(), hashOnly));
                }
                groupNum++;
            }
        }
        return results;
    }

    public static boolean isExcludedFromDuplicates(Path path) {
        String s = path.toString().toLowerCase();
        return s.contains(":\\windows\\")
                || s.contains(":\\program files\\")
                || s.contains(":\\program files (x86)\\")
                || s.contains(":\\programdata\\")
                || s.contains("\\appdata\\")
                || s.contains("\\node_modules\\")
                || s.contains("\\.git\\")
                || s.contains("\\.venv\\")
                || s.contains("\\venv\\")
                || s.contains("\\site-packages\\")
                || s.contains("\\.next\\")
                || s.contains("\\intermediates\\")
                || s.contains("\\.dart_tool\\")
                || s.contains("\\flutter\\")
                || s.contains("\\mingw\\")
                || s.contains("\\build\\");
    }

    public static boolean isCloudPlaceholder(Path path) {
        try {
            Object attr = Files.getAttribute(path, "dos:attributes", java.nio.file.LinkOption.NOFOLLOW_LINKS);
            if (attr instanceof Integer) {
                int bits = (Integer) attr;
                // skip Windows OneDrive offline/cloud-only files so reading doesn't stall downloading
                return (bits & (0x1000 | 0x00400000 | 0x00040000)) != 0;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public static String computeQuickHash(Path path, long fileSize) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        int chunk = 4096;
        ByteBuffer buf = ByteBuffer.allocate(chunk);
        try (SeekableByteChannel ch = Files.newByteChannel(path, StandardOpenOption.READ)) {
            int read = ch.read(buf);
            if (read > 0) {
                buf.flip();
                digest.update(buf);
            }
            if (fileSize > chunk) {
                buf.clear();
                ch.position(Math.max(0, fileSize - chunk));
                read = ch.read(buf);
                if (read > 0) {
                    buf.flip();
                    digest.update(buf);
                }
            }
        }
        return toHex(digest.digest());
    }

    public static String computeFullSha256(Path path) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[524288];
        try (InputStream in = Files.newInputStream(path)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return toHex(digest.digest());
    }

    private static String toHex(byte[] bytes) {
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }

    private void collectFiles(FolderComposite folder, List<FileLeaf> out) {
        for (FileNode child : folder.getChildren()) {
            if (child instanceof FileLeaf) out.add((FileLeaf) child);
            else if (child instanceof FolderComposite) collectFiles((FolderComposite) child, out);
        }
    }

    @Override
    protected void process(List<DuplicateProgress> chunks) {
        if (onProgress != null && !chunks.isEmpty()) {
            onProgress.accept(chunks.get(chunks.size() - 1));
        }
    }
}
