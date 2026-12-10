package ui;

import model.FileLeaf;
import model.FileNode;
import model.FolderComposite;
import util.DiskUtils;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.CubicCurve2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class StorageVisualPanel extends JPanel {

    public enum ViewMode {
        CLUSTER,
        SUNBURST,
        BARS
    }

    private static class VisualItem {
        final FileNode node;
        final String label;
        final long size;
        final Color color;
        final Shape hitShape;
        final int cx;
        final int cy;
        final int radius;
        final int ring;
        final double midAngleRad;
        final double sweepDeg;

        VisualItem(FileNode node, String label, long size, Color color, Shape hitShape,
                   int cx, int cy, int radius, int ring) {
            this(node, label, size, color, hitShape, cx, cy, radius, ring, 0, 0);
        }

        VisualItem(FileNode node, String label, long size, Color color, Shape hitShape,
                   int cx, int cy, int radius, int ring, double midAngleRad, double sweepDeg) {
            this.node = node;
            this.label = label;
            this.size = size;
            this.color = color;
            this.hitShape = hitShape;
            this.cx = cx;
            this.cy = cy;
            this.radius = radius;
            this.ring = ring;
            this.midAngleRad = midAngleRad;
            this.sweepDeg = sweepDeg;
        }
    }

    private ViewMode viewMode = ViewMode.CLUSTER;
    private FolderComposite currentFolder;
    private FileNode selectedNode;
    private VisualItem hoveredItem;
    private final List<VisualItem> items = new ArrayList<>();
    private Shape centerHubShape;
    private int barScrollOffset = 0;
    private int barTotalContentHeight = 0;

    private int lastWidth = -1;
    private int lastHeight = -1;

    private Consumer<FolderComposite> onFolderChanged;
    private Consumer<FileLeaf> onFileSelected;
    private Consumer<FileLeaf> onPreviewFile;
    private Consumer<FileLeaf> onDeleteFile;
    private Consumer<String> onHoverStatus;

    public StorageVisualPanel() {
        setBackground(DiskUtils.BG_BASE);
        ToolTipManager.sharedInstance().registerComponent(this);
        ToolTipManager.sharedInstance().setInitialDelay(100);

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                VisualItem hit = findItemAt(e.getPoint());
                if (hit != hoveredItem) {
                    hoveredItem = hit;
                    repaint();
                    if (onHoverStatus != null) {
                        if (hit != null && hit.node != null) {
                            String type = hit.node.isDirectory() ? "Folder (Click to zoom)" : hit.node.getCategory().getLabel();
                            onHoverStatus.accept(hit.node.getName() + "  |  " + type + "  |  " + DiskUtils.formatSize(hit.size));
                        } else if (currentFolder != null) {
                            onHoverStatus.accept("Viewing: " + currentFolder.getPath() + " (" + DiskUtils.formatSize(currentFolder.getSize()) + ")");
                        }
                    }
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredItem != null) {
                    hoveredItem = null;
                    repaint();
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                VisualItem hit = findItemAt(e.getPoint());
                if (SwingUtilities.isRightMouseButton(e)) {
                    if (hit != null && hit.node != null) {
                        showItemContextMenu(hit.node, e.getPoint());
                    } else {
                        zoomOut();
                    }
                    return;
                }

                if (!SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }

                if (centerHubShape != null && centerHubShape.contains(e.getPoint())) {
                    zoomOut();
                    return;
                }

                if (hit == null || hit.node == null) {
                    return;
                }

                if (hit.node instanceof FolderComposite) {
                    setFolder((FolderComposite) hit.node);
                } else if (hit.node instanceof FileLeaf) {
                    FileLeaf leaf = (FileLeaf) hit.node;
                    selectedNode = leaf;
                    repaint();
                    if (onFileSelected != null) {
                        onFileSelected.accept(leaf);
                    }
                    if (e.getClickCount() >= 2 && onPreviewFile != null) {
                        onPreviewFile.accept(leaf);
                    }
                }
            }
        };

        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(e -> {
            if (viewMode == ViewMode.BARS && barTotalContentHeight > getHeight() - 40) {
                int maxScroll = Math.max(0, barTotalContentHeight - (getHeight() - 60));
                barScrollOffset = Math.max(0, Math.min(maxScroll, barScrollOffset + e.getWheelRotation() * 34));
                lastWidth = -1;
                repaint();
            }
        });
    }

    public void setViewMode(ViewMode mode) {
        this.viewMode = mode;
        this.barScrollOffset = 0;
        refresh();
    }

    public ViewMode getViewMode() {
        return viewMode;
    }

    public void setOnFolderChanged(Consumer<FolderComposite> onFolderChanged) {
        this.onFolderChanged = onFolderChanged;
    }

    public void setOnFileSelected(Consumer<FileLeaf> onFileSelected) {
        this.onFileSelected = onFileSelected;
    }

    public void setOnPreviewFile(Consumer<FileLeaf> onPreviewFile) {
        this.onPreviewFile = onPreviewFile;
    }

    public void setOnDeleteFile(Consumer<FileLeaf> onDeleteFile) {
        this.onDeleteFile = onDeleteFile;
    }

    public void setOnHoverStatus(Consumer<String> onHoverStatus) {
        this.onHoverStatus = onHoverStatus;
    }

    public void setFolder(FolderComposite folder) {
        this.currentFolder = folder;
        this.barScrollOffset = 0;
        refresh();
        if (onFolderChanged != null) {
            onFolderChanged.accept(folder);
        }
    }

    public FolderComposite getCurrentFolder() {
        return currentFolder;
    }

    public void refresh() {
        this.hoveredItem = null;
        this.lastWidth = -1;
        this.lastHeight = -1;
        repaint();
    }

    public void zoomOut() {
        if (currentFolder != null && currentFolder.getParent() instanceof FolderComposite) {
            setFolder((FolderComposite) currentFolder.getParent());
        }
    }

    private void showItemContextMenu(FileNode node, Point p) {
        JPopupMenu menu = new JPopupMenu();
        if (node instanceof FolderComposite) {
            JMenuItem zoom = new JMenuItem("Zoom Into Folder");
            zoom.addActionListener(e -> setFolder((FolderComposite) node));
            menu.add(zoom);
        } else if (node instanceof FileLeaf) {
            FileLeaf leaf = (FileLeaf) node;
            if (onPreviewFile != null) {
                JMenuItem preview = new JMenuItem("Preview in DiskLens");
                preview.addActionListener(e -> onPreviewFile.accept(leaf));
                menu.add(preview);
            }
            JMenuItem openApp = new JMenuItem("Open File");
            openApp.addActionListener(e -> DiskUtils.openWithSystemApp(leaf.getPath()));
            menu.add(openApp);
        }

        if (!"This PC".equals(node.getName())) {
            JMenuItem explorer = new JMenuItem("Show in File Explorer");
            explorer.addActionListener(e -> DiskUtils.showInExplorer(node.getPath()));
            menu.add(explorer);

            JMenuItem copy = new JMenuItem("Copy Path");
            copy.addActionListener(e -> DiskUtils.copyToClipboard(node.getPath().toString()));
            menu.add(copy);
        }

        if (node instanceof FileLeaf && onDeleteFile != null) {
            menu.addSeparator();
            JMenuItem del = new JMenuItem("Delete File");
            del.addActionListener(e -> onDeleteFile.accept((FileLeaf) node));
            menu.add(del);
        }
        menu.show(this, p.x, p.y);
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        VisualItem hit = findItemAt(e.getPoint());
        if (hit == null) return null;
        long total = currentFolder != null ? currentFolder.getSize() : hit.size;
        double pct = total > 0 ? (hit.size * 100.0) / total : 0;
        if (hit.node == null) {
            return "<html><b>" + escapeHtml(hit.label) + "</b><br>Size: " + DiskUtils.formatSize(hit.size) + "</html>";
        }
        String actionHint = hit.node.isDirectory() ? "Click to open folder" : "Click to select • Double-click to preview";
        return "<html><b>" + escapeHtml(hit.node.getName()) + "</b><br>"
                + DiskUtils.formatSize(hit.size) + String.format(" (%.1f%%)", pct) + "<br>"
                + "<span style='color:#94A3B8'>" + actionHint + "</span></html>";
    }

    private String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private VisualItem findItemAt(Point p) {
        for (int i = items.size() - 1; i >= 0; i--) {
            if (items.get(i).hitShape.contains(p)) {
                return items.get(i);
            }
        }
        return null;
    }

    private void rebuildLayout() {
        items.clear();
        centerHubShape = null;
        lastWidth = getWidth();
        lastHeight = getHeight();

        if (currentFolder == null || lastWidth <= 40 || lastHeight <= 40) {
            return;
        }

        List<FileNode> visible = filterNonEmpty(currentFolder.getChildren());
        long totalSize = sumSize(visible);
        if (totalSize <= 0) {
            return;
        }

        if (viewMode == ViewMode.CLUSTER) {
            buildClusterLayout(visible);
        } else if (viewMode == ViewMode.SUNBURST) {
            buildSunburstLayout(visible, totalSize);
        } else {
            buildBarsLayout(visible);
        }
    }

    private void buildClusterLayout(List<FileNode> visible) {
        int maxNodes = 12;
        int count = Math.min(maxNodes, visible.size());
        long maxItemSize = visible.get(0).getSize();

        int cx0 = lastWidth / 2;
        int cy0 = (lastHeight - 20) / 2;
        int minDim = Math.min(lastWidth, lastHeight - 24);
        int orbitInner = (int) (minDim * 0.27);
        int orbitOuter = (int) (minDim * 0.39);
        centerHubShape = new Ellipse2D.Double(cx0 - 48, cy0 - 48, 96, 96);

        boolean twoRings = visible.size() > 7;
        int innerCount = twoRings ? 6 : count;

        for (int i = 0; i < count; i++) {
            FileNode node = visible.get(i);
            boolean inner = i < innerCount;
            int ringTotal = inner ? innerCount : (count - innerCount + (visible.size() > maxNodes ? 1 : 0));
            int ringIdx = inner ? i : (i - innerCount);

            double angle = (2 * Math.PI * ringIdx / ringTotal) - Math.PI / 2 + (inner ? 0 : Math.PI / ringTotal);
            int orbit = inner ? orbitInner : orbitOuter;

            int cx = cx0 + (int) Math.round(Math.cos(angle) * orbit);
            int cy = cy0 + (int) Math.round(Math.sin(angle) * orbit);
            double weight = Math.sqrt((double) node.getSize() / Math.max(1, maxItemSize));
            int radius = (int) Math.round(23 + weight * 30);

            Color c = node.isDirectory() ? getDominantColor((FolderComposite) node) : node.getCategory().getColor();
            Ellipse2D.Double circle = new Ellipse2D.Double(cx - radius, cy - radius, radius * 2.0, radius * 2.0);
            items.add(new VisualItem(node, node.getName(), node.getSize(), c, circle, cx, cy, radius, inner ? 1 : 2));
        }

        if (visible.size() > maxNodes) {
            long otherSize = 0;
            for (int i = maxNodes; i < visible.size(); i++) {
                otherSize += visible.get(i).getSize();
            }
            int ringTotal = count - innerCount + 1;
            int ringIdx = ringTotal - 1;
            double angle = (2 * Math.PI * ringIdx / ringTotal) - Math.PI / 2 + Math.PI / ringTotal;
            int cx = cx0 + (int) Math.round(Math.cos(angle) * orbitOuter);
            int cy = cy0 + (int) Math.round(Math.sin(angle) * orbitOuter);
            Ellipse2D.Double circle = new Ellipse2D.Double(cx - 24, cy - 24, 48, 48);
            items.add(new VisualItem(null, "+" + (visible.size() - maxNodes) + " smaller", otherSize,
                    DiskUtils.TEXT_MUTED, circle, cx, cy, 24, 2));
        }
    }

    private void buildSunburstLayout(List<FileNode> visible, long totalSize) {
        int cx = lastWidth / 2;
        int cy = (lastHeight - 20) / 2;
        int maxR = Math.max(120, Math.min(lastWidth, lastHeight - 30) / 2 - 18);

        int rHub = (int) (maxR * 0.28);
        int r1In = rHub + 8;
        int r1Out = (int) (maxR * 0.62);
        int r2In = r1Out + 6;
        int r2Out = maxR;
        centerHubShape = new Ellipse2D.Double(cx - rHub, cy - rHub, rHub * 2.0, rHub * 2.0);

        double startDeg = 90.0;
        for (FileNode node : visible) {
            double sweep = (node.getSize() * 360.0) / totalSize;
            if (sweep < 1.2) {
                startDeg -= sweep;
                continue;
            }
            double gap = sweep > 4 ? 1.4 : 0.4;
            Color c = node.isDirectory() ? getDominantColor((FolderComposite) node) : node.getCategory().getColor();
            Shape wedge1 = makeAnnularWedge(cx, cy, r1In, r1Out, startDeg - gap / 2, -(sweep - gap));
            double midRad1 = Math.toRadians(startDeg - sweep / 2.0);
            items.add(new VisualItem(node, node.getName(), node.getSize(), c, wedge1,
                    cx, cy, (r1In + r1Out) / 2, 1, midRad1, sweep));

            // Ring 2 breakdown for subfolders with enough angular width
            if (node instanceof FolderComposite && sweep >= 10.0) {
                FolderComposite sub = (FolderComposite) node;
                List<FileNode> subKids = filterNonEmpty(sub.getChildren());
                long subTotal = sumSize(subKids);
                if (subTotal > 0) {
                    double subStart = startDeg - gap / 2;
                    double subAvail = sweep - gap;
                    for (FileNode child : subKids) {
                        double childSweep = (child.getSize() * subAvail) / subTotal;
                        if (childSweep < 1.5) {
                            subStart -= childSweep;
                            continue;
                        }
                        double cGap = childSweep > 4 ? 1.0 : 0.3;
                        Color cc = child.isDirectory() ? getDominantColor((FolderComposite) child) : child.getCategory().getColor();
                        Shape wedge2 = makeAnnularWedge(cx, cy, r2In, r2Out, subStart - cGap / 2, -(childSweep - cGap));
                        items.add(new VisualItem(child, child.getName(), child.getSize(), cc, wedge2, cx, cy, 2, 2));
                        subStart -= childSweep;
                    }
                }
            }
            startDeg -= sweep;
        }
    }

    private Shape makeAnnularWedge(int cx, int cy, int rIn, int rOut, double startDeg, double extentDeg) {
        Path2D.Double path = new Path2D.Double();
        Arc2D.Double outer = new Arc2D.Double(cx - rOut, cy - rOut, rOut * 2.0, rOut * 2.0, startDeg, extentDeg, Arc2D.OPEN);
        Arc2D.Double inner = new Arc2D.Double(cx - rIn, cy - rIn, rIn * 2.0, rIn * 2.0, startDeg + extentDeg, -extentDeg, Arc2D.OPEN);
        path.append(outer, false);
        path.append(inner, true);
        path.closePath();
        return path;
    }

    private void buildBarsLayout(List<FileNode> visible) {
        int rowH = 44;
        int gap = 8;
        int padX = 18;
        int startY = 16 - barScrollOffset;
        int rowW = Math.max(200, lastWidth - padX * 2);

        barTotalContentHeight = visible.size() * (rowH + gap) + 40;
        for (int i = 0; i < visible.size(); i++) {
            FileNode node = visible.get(i);
            int y = startY + i * (rowH + gap);
            Color c = node.isDirectory() ? getDominantColor((FolderComposite) node) : node.getCategory().getColor();
            Rectangle rect = new Rectangle(padX, y, rowW, rowH);
            items.add(new VisualItem(node, node.getName(), node.getSize(), c, rect, padX, y, rowW, 1));
        }
    }

    private Color getDominantColor(FolderComposite folder) {
        var map = folder.getCategoryBreakdown();
        FileNode.FileCategory best = FileNode.FileCategory.OTHER;
        long max = -1;
        for (var e : map.entrySet()) {
            if (e.getValue() > max) {
                max = e.getValue();
                best = e.getKey();
            }
        }
        return max > 0 ? best.getColor() : DiskUtils.ACCENT_BLUE;
    }

    private List<FileNode> filterNonEmpty(List<FileNode> nodes) {
        List<FileNode> out = new ArrayList<>();
        for (FileNode n : nodes) {
            if (n.getSize() > 0) out.add(n);
        }
        return out;
    }

    private long sumSize(List<FileNode> nodes) {
        long total = 0;
        for (FileNode n : nodes) total += n.getSize();
        return total;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        if (getWidth() != lastWidth || getHeight() != lastHeight) {
            rebuildLayout();
        }

        if (currentFolder == null) {
            drawEmptyMessage(g2, "Select a folder or drive to visualize");
            g2.dispose();
            return;
        }
        if (items.isEmpty()) {
            drawEmptyMessage(g2, "This folder has no non-empty files");
            g2.dispose();
            return;
        }

        if (viewMode == ViewMode.CLUSTER) {
            paintCluster(g2);
        } else if (viewMode == ViewMode.SUNBURST) {
            paintSunburst(g2);
        } else {
            paintBars(g2);
        }

        // Bottom hint bar
        g2.setColor(DiskUtils.BG_BASE);
        g2.fillRect(0, getHeight() - 24, getWidth(), 24);
        g2.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        g2.setColor(DiskUtils.TEXT_MUTED);
        String hint = "Click folder to zoom  \u2022  Click file to inspect/copy/open  \u2022  Right-click menu or go back";
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(hint, (getWidth() - fm.stringWidth(hint)) / 2, getHeight() - 7);
        g2.dispose();
    }

    private void paintCluster(Graphics2D g2) {
        int cx0 = lastWidth / 2;
        int cy0 = (lastHeight - 20) / 2;
        int minDim = Math.min(lastWidth, lastHeight - 24);
        int r1 = (int) (minDim * 0.27);
        int r2 = (int) (minDim * 0.39);

        g2.setColor(new Color(45, 53, 72, 70));
        g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 0, new float[]{4, 6}, 0));
        g2.drawOval(cx0 - r1, cy0 - r1, r1 * 2, r1 * 2);
        if (items.size() > 7) {
            g2.drawOval(cx0 - r2, cy0 - r2, r2 * 2, r2 * 2);
        }

        for (VisualItem item : items) {
            boolean hovered = (item == hoveredItem);
            g2.setColor(new Color(item.color.getRed(), item.color.getGreen(), item.color.getBlue(), hovered ? 220 : 78));
            g2.setStroke(new BasicStroke(hovered ? 2.4f : 1.4f));
            double ctrlX = (cx0 + item.cx) / 2.0 + (item.cy - cy0) * 0.14;
            double ctrlY = (cy0 + item.cy) / 2.0 - (item.cx - cx0) * 0.14;
            g2.draw(new CubicCurve2D.Double(cx0, cy0, ctrlX, ctrlY, ctrlX, ctrlY, item.cx, item.cy));
        }

        drawCenterHub(g2, cx0, cy0, 48, currentFolder.getName(), DiskUtils.formatSize(currentFolder.getSize()));

        Font nameFont = new Font("Segoe UI", Font.BOLD, 11);
        Font sizeFont = new Font("Segoe UI", Font.PLAIN, 10);
        for (VisualItem item : items) {
            boolean hovered = (item == hoveredItem);
            boolean selected = (item.node != null && item.node == selectedNode);
            Color top = blend(item.color, DiskUtils.BG_SURFACE, hovered ? 0.10 : 0.24);
            Color bot = blend(item.color, DiskUtils.BG_BASE, hovered ? 0.28 : 0.48);

            g2.setPaint(new GradientPaint(item.cx, item.cy - item.radius, top, item.cx, item.cy + item.radius, bot));
            g2.fill(item.hitShape);

            g2.setColor(selected ? DiskUtils.ACCENT_EMERALD : (hovered ? Color.WHITE : item.color));
            g2.setStroke(new BasicStroke(selected || hovered ? 2.4f : 1.4f));
            g2.draw(item.hitShape);

            g2.setFont(nameFont);
            FontMetrics fm = g2.getFontMetrics();
            String lbl = fitText(item.label, fm, item.radius * 2 - 12);
            g2.setColor(DiskUtils.TEXT_PRIMARY);
            g2.drawString(lbl, item.cx - fm.stringWidth(lbl) / 2, item.cy);

            g2.setFont(sizeFont);
            FontMetrics fmS = g2.getFontMetrics();
            String sz = DiskUtils.formatSize(item.size);
            g2.setColor(DiskUtils.TEXT_SECONDARY);
            g2.drawString(sz, item.cx - fmS.stringWidth(sz) / 2, item.cy + 13);
        }
    }

    private void paintSunburst(Graphics2D g2) {
        int cx = lastWidth / 2;
        int cy = (lastHeight - 20) / 2;
        int maxR = Math.max(120, Math.min(lastWidth, lastHeight - 30) / 2 - 18);
        int rHub = (int) (maxR * 0.28);

        for (VisualItem item : items) {
            boolean hovered = (item == hoveredItem);
            boolean selected = (item.node != null && item.node == selectedNode);
            double mix = item.ring == 1 ? (hovered ? 0.12 : 0.28) : (hovered ? 0.18 : 0.40);
            g2.setColor(blend(item.color, DiskUtils.BG_SURFACE, mix));
            g2.fill(item.hitShape);

            g2.setColor(selected ? DiskUtils.ACCENT_EMERALD : (hovered ? Color.WHITE : DiskUtils.BG_BASE));
            g2.setStroke(new BasicStroke(selected || hovered ? 2.0f : 1.3f));
            g2.draw(item.hitShape);

            if (item.ring == 1 && item.sweepDeg >= 30.0) {
                int lx = cx + (int) Math.round(Math.cos(item.midAngleRad) * item.radius);
                int ly = cy - (int) Math.round(Math.sin(item.midAngleRad) * item.radius);
                g2.setFont(new Font("Segoe UI", Font.BOLD, 11));
                FontMetrics fm = g2.getFontMetrics();
                String lbl = fitText(item.label, fm, 68);
                g2.setColor(DiskUtils.TEXT_PRIMARY);
                g2.drawString(lbl, lx - fm.stringWidth(lbl) / 2, ly + 4);
            }
        }

        String hubTitle = hoveredItem != null ? hoveredItem.label : currentFolder.getName();
        String hubSub = hoveredItem != null
                ? DiskUtils.formatSize(hoveredItem.size)
                : DiskUtils.formatSize(currentFolder.getSize());
        drawCenterHub(g2, cx, cy, rHub, hubTitle, hubSub);
    }

    private void paintBars(Graphics2D g2) {
        long maxSize = items.get(0).size;
        long totalSize = currentFolder.getSize();
        Font nameFont = new Font("Segoe UI", Font.BOLD, 12);
        Font metaFont = new Font("Segoe UI", Font.PLAIN, 12);

        Shape oldClip = g2.getClip();
        g2.clipRect(0, 0, getWidth(), getHeight() - 26);

        for (VisualItem item : items) {
            Rectangle r = item.hitShape.getBounds();
            if (r.y + r.height < 0 || r.y > getHeight() - 26) continue;

            boolean hovered = (item == hoveredItem);
            boolean selected = (item.node != null && item.node == selectedNode);

            g2.setColor(hovered ? DiskUtils.BG_HOVER : DiskUtils.BG_SURFACE);
            g2.fillRoundRect(r.x, r.y, r.width, r.height, 10, 10);
            g2.setColor(selected ? DiskUtils.ACCENT_EMERALD : (hovered ? DiskUtils.ACCENT_BLUE : DiskUtils.BORDER));
            g2.drawRoundRect(r.x, r.y, r.width, r.height, 10, 10);

            // Category / folder dot
            g2.setColor(item.color);
            if (item.node != null && item.node.isDirectory()) {
                g2.fillRoundRect(r.x + 12, r.y + 15, 14, 11, 3, 3);
                g2.fillRoundRect(r.x + 12, r.y + 13, 7, 3, 2, 2);
            } else {
                g2.fillOval(r.x + 14, r.y + 16, 10, 10);
            }

            // Label + right-side size & percentage
            g2.setFont(nameFont);
            FontMetrics fmName = g2.getFontMetrics();
            double pct = totalSize > 0 ? (item.size * 100.0) / totalSize : 0;
            String rightTxt = DiskUtils.formatSize(item.size) + String.format("  (%.1f%%)", pct);

            g2.setFont(metaFont);
            FontMetrics fmMeta = g2.getFontMetrics();
            int rightW = fmMeta.stringWidth(rightTxt);
            int barStart = r.x + 36;
            int barAreaW = Math.max(80, r.width - rightW - 60);

            g2.setFont(nameFont);
            g2.setColor(DiskUtils.TEXT_PRIMARY);
            String title = fitText(item.label, fmName, Math.min(260, barAreaW));
            g2.drawString(title, barStart, r.y + 19);

            g2.setFont(metaFont);
            g2.setColor(DiskUtils.TEXT_SECONDARY);
            g2.drawString(rightTxt, r.x + r.width - rightW - 14, r.y + 26);

            // Proportional bar underneath name
            int barY = r.y + 27;
            int barW = r.width - rightW - 64;
            if (barW > 40) {
                g2.setColor(DiskUtils.BG_BASE);
                g2.fillRoundRect(barStart, barY, barW, 7, 4, 4);
                int fillW = Math.max(4, (int) Math.round(barW * ((double) item.size / Math.max(1, maxSize))));
                g2.setColor(item.color);
                g2.fillRoundRect(barStart, barY, fillW, 7, 4, 4);
            }
        }
        g2.setClip(oldClip);
    }

    private void drawCenterHub(Graphics2D g2, int cx, int cy, int r, String title, String sub) {
        GradientPaint gp = new GradientPaint(cx, cy - r, DiskUtils.BG_HOVER, cx, cy + r, DiskUtils.BG_SURFACE);
        g2.setPaint(gp);
        g2.fillOval(cx - r, cy - r, r * 2, r * 2);
        g2.setColor(DiskUtils.ACCENT_BLUE);
        g2.setStroke(new BasicStroke(2f));
        g2.drawOval(cx - r, cy - r, r * 2, r * 2);

        g2.setFont(new Font("Segoe UI", Font.BOLD, 12));
        FontMetrics fm1 = g2.getFontMetrics();
        String t = fitText(title, fm1, r * 2 - 16);
        g2.setColor(DiskUtils.TEXT_PRIMARY);
        g2.drawString(t, cx - fm1.stringWidth(t) / 2, cy - 2);

        g2.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        FontMetrics fm2 = g2.getFontMetrics();
        g2.setColor(DiskUtils.TEXT_SECONDARY);
        g2.drawString(sub, cx - fm2.stringWidth(sub) / 2, cy + 14);
    }

    private Color blend(Color c1, Color c2, double ratio) {
        double inv = 1.0 - ratio;
        int r = (int) Math.round(c1.getRed() * inv + c2.getRed() * ratio);
        int g = (int) Math.round(c1.getGreen() * inv + c2.getGreen() * ratio);
        int b = (int) Math.round(c1.getBlue() * inv + c2.getBlue() * ratio);
        return new Color(Math.max(0, Math.min(255, r)), Math.max(0, Math.min(255, g)), Math.max(0, Math.min(255, b)));
    }

    private String fitText(String text, FontMetrics fm, int maxWidth) {
        if (fm.stringWidth(text) <= maxWidth) return text;
        String dots = "...";
        int limit = maxWidth - fm.stringWidth(dots);
        if (limit <= 0) return "";
        int len = text.length();
        while (len > 0 && fm.stringWidth(text.substring(0, len)) > limit) len--;
        return text.substring(0, len) + dots;
    }

    private void drawEmptyMessage(Graphics2D g2, String msg) {
        g2.setColor(DiskUtils.TEXT_MUTED);
        g2.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(msg, (getWidth() - fm.stringWidth(msg)) / 2, (getHeight() + fm.getAscent()) / 2);
    }
}
