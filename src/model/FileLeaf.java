package model;

import java.nio.file.Path;

public class FileLeaf extends FileNode {

    private final long size;
    private final FileCategory category;

    public FileLeaf(String name, Path path, FileNode parent, long size, FileCategory category) {
        super(name, path, parent);
        this.size = size;
        this.category = category;
    }

    @Override
    public long getSize() {
        return size;
    }

    @Override
    public int getFileCount() {
        return 1;
    }

    @Override
    public boolean isDirectory() {
        return false;
    }

    @Override
    public FileCategory getCategory() {
        return category;
    }
}
