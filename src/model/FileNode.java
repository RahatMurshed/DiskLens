package model;

import java.awt.Color;
import java.nio.file.Path;

public abstract class FileNode implements Comparable<FileNode> {

    public enum FileCategory {
        VIDEO("Video", new Color(217, 70, 102)),
        IMAGE("Image", new Color(217, 138, 43)),
        DOCUMENT("Document", new Color(59, 130, 214)),
        CODE("Code", new Color(36, 168, 126)),
        OTHER("Other", new Color(114, 105, 198)),
        FOLDER("Folder", new Color(45, 53, 72));

        private final String label;
        private final Color color;

        FileCategory(String label, Color color) {
            this.label = label;
            this.color = color;
        }

        public String getLabel() {
            return label;
        }

        public Color getColor() {
            return color;
        }
    }

    private final String name;
    private final Path path;
    private final FileNode parent;

    protected FileNode(String name, Path path, FileNode parent) {
        this.name = name;
        this.path = path;
        this.parent = parent;
    }

    public String getName() {
        return name;
    }

    public Path getPath() {
        return path;
    }

    public FileNode getParent() {
        return parent;
    }

    public abstract long getSize();

    public abstract int getFileCount();

    public abstract boolean isDirectory();

    public abstract FileCategory getCategory();

    @Override
    public int compareTo(FileNode other) {
        return Long.compare(other.getSize(), this.getSize());
    }

    @Override
    public String toString() {
        return name;
    }
}
