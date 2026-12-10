package ui;

import model.FileLeaf;
import model.FileNode;
import model.FolderComposite;
import util.DiskUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.TreeExpansionEvent;
import javax.swing.event.TreeWillExpandListener;
import javax.swing.tree.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Enumeration;
import java.util.function.Consumer;

public class ExplorerTreePanel extends JPanel {

    private static final String PLACEHOLDER = "__LOADING__";

    private final DefaultTreeModel treeModel;
    private final JTree tree;
    private FolderComposite rootFolder;
    private Consumer<FolderComposite> onFolderSelected;
    private Consumer<FileLeaf> onFileSelected;
    private Consumer<FileLeaf> onPreviewFile;
    private boolean suppressSelectionEvent = false;

    public ExplorerTreePanel() {
        setLayout(new BorderLayout());
        setBackground(DiskUtils.BG_SURFACE);

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(DiskUtils.BG_SURFACE);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DiskUtils.BORDER),
                new EmptyBorder(9, 12, 9, 12)
        ));
        JLabel title = new JLabel("FILE EXPLORER");
        title.setFont(new Font("Segoe UI", Font.BOLD, 11));
        title.setForeground(DiskUtils.TEXT_SECONDARY);
        header.add(title, BorderLayout.WEST);
        add(header, BorderLayout.NORTH);

        DefaultMutableTreeNode emptyRoot = new DefaultMutableTreeNode("No folder scanned");
        treeModel = new DefaultTreeModel(emptyRoot);
        tree = new JTree(treeModel);
        tree.setBackground(DiskUtils.BG_SURFACE);
        tree.setRowHeight(24);
        tree.setShowsRootHandles(true);
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.setCellRenderer(new ExplorerCellRenderer());

        // Lazy load children when user expands a folder
        tree.addTreeWillExpandListener(new TreeWillExpandListener() {
            @Override
            public void treeWillExpand(TreeExpansionEvent event) {
                DefaultMutableTreeNode node = (DefaultMutableTreeNode) event.getPath().getLastPathComponent();
                loadChildrenIfNeeded(node);
            }

            @Override
            public void treeWillCollapse(TreeExpansionEvent event) {
            }
        });

        tree.addTreeSelectionListener(e -> {
            if (suppressSelectionEvent) {
                return;
            }
            DefaultMutableTreeNode selected = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
            if (selected == null) return;
            if (selected.getUserObject() instanceof FolderComposite && onFolderSelected != null) {
                onFolderSelected.accept((FolderComposite) selected.getUserObject());
            } else if (selected.getUserObject() instanceof FileLeaf && onFileSelected != null) {
                onFileSelected.accept((FileLeaf) selected.getUserObject());
            }
        });

        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) { maybeShowContextMenu(e); }
            @Override
            public void mouseReleased(MouseEvent e) { maybeShowContextMenu(e); }
        });

        JScrollPane scroll = new JScrollPane(tree);
        DiskUtils.styleScrollPane(scroll, DiskUtils.BG_SURFACE);
        add(scroll, BorderLayout.CENTER);
    }

    public void setOnFolderSelected(Consumer<FolderComposite> onFolderSelected) {
        this.onFolderSelected = onFolderSelected;
    }

    public void setOnFileSelected(Consumer<FileLeaf> onFileSelected) {
        this.onFileSelected = onFileSelected;
    }

    public void setOnPreviewFile(Consumer<FileLeaf> onPreviewFile) {
        this.onPreviewFile = onPreviewFile;
    }

    public void setRootFolder(FolderComposite root) {
        this.rootFolder = root;
        if (root == null) {
            treeModel.setRoot(new DefaultMutableTreeNode("No folder scanned"));
            return;
        }
        DefaultMutableTreeNode rootNode = createTreeNode(root);
        loadChildrenIfNeeded(rootNode);
        treeModel.setRoot(rootNode);
        tree.expandRow(0);
    }

    public void selectFolder(FolderComposite target) {
        if (rootFolder == null || target == null) {
            return;
        }
        java.util.List<FolderComposite> chain = new java.util.ArrayList<>();
        FileNode cursor = target;
        while (cursor instanceof FolderComposite) {
            chain.add(0, (FolderComposite) cursor);
            cursor = cursor.getParent();
        }

        DefaultMutableTreeNode current = (DefaultMutableTreeNode) treeModel.getRoot();
        for (int i = 1; i < chain.size(); i++) {
            loadChildrenIfNeeded(current);
            FolderComposite nextFolder = chain.get(i);
            DefaultMutableTreeNode match = findChildNode(current, nextFolder);
            if (match == null) {
                break;
            }
            current = match;
        }

        suppressSelectionEvent = true;
        TreePath path = new TreePath(current.getPath());
        tree.expandPath(path);
        tree.setSelectionPath(path);
        tree.scrollPathToVisible(path);
        suppressSelectionEvent = false;
    }

    public void refreshTree() {
        if (rootFolder != null) {
            setRootFolder(rootFolder);
        }
    }

    private DefaultMutableTreeNode createTreeNode(FileNode fileNode) {
        DefaultMutableTreeNode treeNode = new DefaultMutableTreeNode(fileNode);
        if (fileNode instanceof FolderComposite && !((FolderComposite) fileNode).getChildren().isEmpty()) {
            treeNode.add(new DefaultMutableTreeNode(PLACEHOLDER));
        }
        return treeNode;
    }

    private void loadChildrenIfNeeded(DefaultMutableTreeNode node) {
        if (node.getChildCount() == 1) {
            DefaultMutableTreeNode first = (DefaultMutableTreeNode) node.getFirstChild();
            if (PLACEHOLDER.equals(first.getUserObject()) && node.getUserObject() instanceof FolderComposite) {
                node.removeAllChildren();
                FolderComposite folder = (FolderComposite) node.getUserObject();
                for (FileNode child : folder.getChildren()) {
                    node.add(createTreeNode(child));
                }
                treeModel.nodeStructureChanged(node);
            }
        }
    }

    private DefaultMutableTreeNode findChildNode(DefaultMutableTreeNode parent, FolderComposite target) {
        Enumeration<?> children = parent.children();
        while (children.hasMoreElements()) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) children.nextElement();
            if (child.getUserObject() == target) {
                return child;
            }
        }
        return null;
    }

    private void maybeShowContextMenu(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            return;
        }
        TreePath path = tree.getPathForLocation(e.getX(), e.getY());
        if (path == null) {
            return;
        }
        tree.setSelectionPath(path);
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
        if (!(node.getUserObject() instanceof FileNode)) {
            return;
        }
        FileNode fileNode = (FileNode) node.getUserObject();

        JPopupMenu menu = new JPopupMenu();
        if (fileNode instanceof FolderComposite && onFolderSelected != null) {
            JMenuItem zoomItem = new JMenuItem("Zoom Here");
            zoomItem.addActionListener(ev -> onFolderSelected.accept((FolderComposite) fileNode));
            menu.add(zoomItem);
        } else if (fileNode instanceof FileLeaf) {
            FileLeaf leaf = (FileLeaf) fileNode;
            if (onPreviewFile != null) {
                JMenuItem previewItem = new JMenuItem("Preview in DiskLens");
                previewItem.addActionListener(ev -> onPreviewFile.accept(leaf));
                menu.add(previewItem);
            }
            JMenuItem openAppItem = new JMenuItem("Open File");
            openAppItem.addActionListener(ev -> DiskUtils.openWithSystemApp(leaf.getPath()));
            menu.add(openAppItem);
        }

        if (!"This PC".equals(fileNode.getName())) {
            JMenuItem openExplorer = new JMenuItem("Show in File Explorer");
            openExplorer.addActionListener(ev -> DiskUtils.showInExplorer(fileNode.getPath()));
            menu.add(openExplorer);

            JMenuItem copyPath = new JMenuItem("Copy Path");
            copyPath.addActionListener(ev -> DiskUtils.copyToClipboard(fileNode.getPath().toString()));
            menu.add(copyPath);
        }
        menu.show(tree, e.getX(), e.getY());
    }

    private static class ExplorerCellRenderer extends JPanel implements TreeCellRenderer {
        private final JLabel nameLabel = new JLabel();
        private final JLabel sizeLabel = new JLabel();
        private Color badgeColor = DiskUtils.TEXT_SECONDARY;
        private boolean isFolder = false;
        private boolean isSelected = false;
        private double parentShare = 0;

        ExplorerCellRenderer() {
            setLayout(new BorderLayout(8, 0));
            setBorder(new EmptyBorder(2, 4, 2, 8));
            nameLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            sizeLabel.setFont(new Font("Segoe UI", Font.PLAIN, 11));

            JPanel left = new JPanel(new BorderLayout(6, 0));
            left.setOpaque(false);
            JComponent icon = new JComponent() {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(badgeColor);
                    if (isFolder) {
                        g2.fillRoundRect(1, 3, 12, 9, 3, 3);
                        g2.fillRoundRect(1, 2, 6, 3, 2, 2);
                    } else {
                        g2.fillOval(3, 4, 8, 8);
                    }
                    g2.dispose();
                }
            };
            icon.setPreferredSize(new Dimension(14, 14));
            left.add(icon, BorderLayout.WEST);
            left.add(nameLabel, BorderLayout.CENTER);

            add(left, BorderLayout.CENTER);
            add(sizeLabel, BorderLayout.EAST);
        }

        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected,
                                                      boolean expanded, boolean leaf, int row, boolean hasFocus) {
            this.isSelected = selected;
            setOpaque(true);
            setBackground(selected ? DiskUtils.BG_HOVER : DiskUtils.BG_SURFACE);

            DefaultMutableTreeNode treeNode = (DefaultMutableTreeNode) value;
            if (treeNode.getUserObject() instanceof FileNode) {
                FileNode fn = (FileNode) treeNode.getUserObject();
                isFolder = fn.isDirectory();
                badgeColor = isFolder ? new Color(245, 180, 65) : fn.getCategory().getColor();
                nameLabel.setText(fn.getName());
                nameLabel.setForeground(selected ? Color.WHITE : DiskUtils.TEXT_PRIMARY);
                sizeLabel.setText(DiskUtils.formatSize(fn.getSize()));
                sizeLabel.setForeground(DiskUtils.TEXT_MUTED);

                long parentSize = fn.getParent() != null ? fn.getParent().getSize() : fn.getSize();
                parentShare = parentSize > 0 ? Math.min(1.0, (double) fn.getSize() / parentSize) : 0;
            } else {
                isFolder = false;
                badgeColor = DiskUtils.TEXT_MUTED;
                nameLabel.setText(String.valueOf(value));
                nameLabel.setForeground(DiskUtils.TEXT_MUTED);
                sizeLabel.setText("");
                parentShare = 0;
            }
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (parentShare > 0.01 && !isSelected) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setColor(new Color(badgeColor.getRed(), badgeColor.getGreen(), badgeColor.getBlue(), 26));
                int w = (int) (getWidth() * parentShare);
                g2.fillRect(0, getHeight() - 2, w, 2);
                g2.dispose();
            }
        }
    }
}
