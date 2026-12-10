package model;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class FolderComposite extends FileNode {

    private final List<FileNode> children = new ArrayList<>();
    private long cachedSize = -1;
    private int cachedFileCount = -1;

    public FolderComposite(String name, Path path, FileNode parent) {
        super(name, path, parent);
    }

    public synchronized void addChild(FileNode child) {
        children.add(child);
        invalidateCache();
    }

    // Used during initial parallel scan so we don't walk parent caches millions of times
    public void addChildDirect(FileNode child) {
        synchronized (children) {
            children.add(child);
        }
    }

    public void finalizeTotals() {
        long sizeSum = 0;
        int fileSum = 0;
        for (FileNode child : children) {
            if (child instanceof FolderComposite) {
                ((FolderComposite) child).finalizeTotals();
            }
            sizeSum += child.getSize();
            fileSum += child.getFileCount();
        }
        Collections.sort(children);
        cachedSize = sizeSum;
        cachedFileCount = fileSum;
    }

    public List<FileNode> getChildren() {
        return Collections.unmodifiableList(children);
    }

    public void sortChildren() {
        Collections.sort(children);
        for (FileNode child : children) {
            if (child instanceof FolderComposite) {
                ((FolderComposite) child).sortChildren();
            }
        }
    }

    public boolean removeByPath(Path targetPath) {
        Iterator<FileNode> it = children.iterator();
        while (it.hasNext()) {
            FileNode child = it.next();
            if (!child.isDirectory() && child.getPath().equals(targetPath)) {
                it.remove();
                invalidateCache();
                return true;
            }
            if (child instanceof FolderComposite && ((FolderComposite) child).removeByPath(targetPath)) {
                return true;
            }
        }
        return false;
    }

    public Map<FileCategory, Long> getCategoryBreakdown() {
        Map<FileCategory, Long> totals = new EnumMap<>(FileCategory.class);
        collectCategorySizes(this, totals);
        return totals;
    }

    private void collectCategorySizes(FolderComposite folder, Map<FileCategory, Long> totals) {
        for (FileNode child : folder.children) {
            if (child instanceof FileLeaf) {
                totals.merge(child.getCategory(), child.getSize(), Long::sum);
            } else if (child instanceof FolderComposite) {
                collectCategorySizes((FolderComposite) child, totals);
            }
        }
    }

    public List<FileLeaf> getTopLargestFiles(int limit) {
        List<FileLeaf> all = new ArrayList<>();
        collectLeaves(this, all);
        Collections.sort(all);
        if (all.size() > limit) {
            return new ArrayList<>(all.subList(0, limit));
        }
        return all;
    }

    private void collectLeaves(FolderComposite folder, List<FileLeaf> out) {
        for (FileNode child : folder.children) {
            if (child instanceof FileLeaf) {
                out.add((FileLeaf) child);
            } else if (child instanceof FolderComposite) {
                collectLeaves((FolderComposite) child, out);
            }
        }
    }

    public void invalidateCache() {
        cachedSize = -1;
        cachedFileCount = -1;
        if (getParent() instanceof FolderComposite) {
            ((FolderComposite) getParent()).invalidateCache();
        }
    }

    @Override
    public long getSize() {
        if (cachedSize >= 0) {
            return cachedSize;
        }
        long total = 0;
        for (FileNode child : children) {
            total += child.getSize();
        }
        cachedSize = total;
        return total;
    }

    @Override
    public int getFileCount() {
        if (cachedFileCount >= 0) {
            return cachedFileCount;
        }
        int total = 0;
        for (FileNode child : children) {
            total += child.getFileCount();
        }
        cachedFileCount = total;
        return total;
    }

    @Override
    public boolean isDirectory() {
        return true;
    }

    @Override
    public FileCategory getCategory() {
        return FileCategory.FOLDER;
    }
}
