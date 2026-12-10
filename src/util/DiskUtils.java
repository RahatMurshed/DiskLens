package util;

import model.FileNode.FileCategory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileSystemView;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class DiskUtils {

    public static final Color BG_BASE = new Color(15, 17, 23);
    public static final Color BG_SURFACE = new Color(22, 25, 34);
    public static final Color BG_ELEVATED = new Color(30, 35, 48);
    public static final Color BG_HOVER = new Color(40, 47, 65);
    public static final Color BORDER = new Color(45, 53, 72);

    public static final Color TEXT_PRIMARY = new Color(241, 245, 249);
    public static final Color TEXT_SECONDARY = new Color(148, 163, 184);
    public static final Color TEXT_MUTED = new Color(100, 116, 139);

    public static final Color ACCENT_BLUE = new Color(59, 130, 246);
    public static final Color ACCENT_INDIGO = new Color(99, 102, 241);
    public static final Color ACCENT_EMERALD = new Color(16, 185, 129);
    public static final Color ACCENT_AMBER = new Color(245, 158, 11);
    public static final Color ACCENT_RED = new Color(225, 29, 72);

    public static class DriveInfo {
        private final Path path;
        private final String displayName;
        private final long totalBytes;
        private final long usedBytes;

        public DriveInfo(Path path, String displayName, long totalBytes, long usedBytes) {
            this.path = path;
            this.displayName = displayName;
            this.totalBytes = totalBytes;
            this.usedBytes = usedBytes;
        }

        public Path getPath() { return path; }
        public String getDisplayName() { return displayName; }
        public long getTotalBytes() { return totalBytes; }
        public long getUsedBytes() { return usedBytes; }
        public long getFreeBytes() { return Math.max(0, totalBytes - usedBytes); }
    }

    private DiskUtils() {
    }

    public static List<DriveInfo> getSystemDrives() {
        List<DriveInfo> drives = new ArrayList<>();
        FileSystemView fsv = FileSystemView.getFileSystemView();
        File[] roots = File.listRoots();
        if (roots == null) {
            return drives;
        }
        for (File root : roots) {
            long total = root.getTotalSpace();
            if (total <= 0) {
                continue;
            }
            long usable = root.getUsableSpace();
            long used = Math.max(0, total - usable);
            String label = fsv.getSystemDisplayName(root);
            if (label == null || label.isBlank()) {
                label = root.getAbsolutePath();
            }
            drives.add(new DriveInfo(root.toPath(), label, total, used));
        }
        return drives;
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes;
        int idx = -1;
        while (value >= 1024 && idx < units.length - 1) {
            value /= 1024.0;
            idx++;
        }
        return String.format("%.2f %s", value, units[idx]);
    }

    public static FileCategory detectCategory(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return FileCategory.OTHER;
        }
        String ext = fileName.substring(dot + 1).toLowerCase();
        switch (ext) {
            case "mp4": case "mkv": case "avi": case "mov":
            case "wmv": case "flv": case "webm": case "m4v": case "mts":
                return FileCategory.VIDEO;
            case "jpg": case "jpeg": case "png": case "gif":
            case "bmp": case "webp": case "svg": case "ico":
            case "heic": case "tiff":
                return FileCategory.IMAGE;
            case "pdf": case "doc": case "docx": case "txt":
            case "md": case "xls": case "xlsx": case "ppt":
            case "pptx": case "csv": case "rtf": case "epub":
                return FileCategory.DOCUMENT;
            case "java": case "py": case "js": case "ts":
            case "html": case "css": case "c": case "cpp":
            case "h": case "json": case "xml": case "sql":
            case "sh": case "kt": case "go": case "rs":
            case "php": case "yml": case "yaml":
                return FileCategory.CODE;
            default:
                return FileCategory.OTHER;
        }
    }

    public static String getRankTitle(long reclaimedBytes) {
        if (reclaimedBytes <= 0) return "Clutter Rookie";
        if (reclaimedBytes < 5L * 1024 * 1024) return "Disk Cleaner";
        if (reclaimedBytes < 50L * 1024 * 1024) return "Space Hunter";
        return "Storage Ninja";
    }

    public static Color getRankColor(long reclaimedBytes) {
        if (reclaimedBytes <= 0) return BG_ELEVATED;
        if (reclaimedBytes < 5L * 1024 * 1024) return ACCENT_EMERALD;
        if (reclaimedBytes < 50L * 1024 * 1024) return ACCENT_BLUE;
        return ACCENT_AMBER;
    }

    public static void applyDarkTheme() {
        try {
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) {
                    UIManager.setLookAndFeel(info.getClassName());
                    break;
                }
            }
        } catch (Exception ignored) {
        }

        UIManager.put("control", BG_SURFACE);
        UIManager.put("info", BG_ELEVATED);
        UIManager.put("nimbusBase", BG_SURFACE);
        UIManager.put("nimbusBlueGrey", BG_ELEVATED);
        UIManager.put("nimbusLightBackground", BG_BASE);
        UIManager.put("nimbusSelectionBackground", ACCENT_BLUE);
        UIManager.put("nimbusFocus", ACCENT_BLUE);
        UIManager.put("nimbusOrange", ACCENT_BLUE);
        UIManager.put("nimbusDisabledText", TEXT_MUTED);
        UIManager.put("text", TEXT_PRIMARY);

        UIManager.put("Panel.background", BG_BASE);
        UIManager.put("OptionPane.background", BG_SURFACE);
        UIManager.put("OptionPane.messageForeground", TEXT_PRIMARY);
        UIManager.put("Label.foreground", TEXT_PRIMARY);
        UIManager.put("TextField.background", BG_ELEVATED);
        UIManager.put("TextField.foreground", TEXT_PRIMARY);
        UIManager.put("List.background", BG_BASE);
        UIManager.put("List.foreground", TEXT_PRIMARY);
        UIManager.put("Tree.background", BG_SURFACE);
        UIManager.put("Tree.foreground", TEXT_PRIMARY);
        UIManager.put("Table.background", BG_BASE);
        UIManager.put("Table.foreground", TEXT_PRIMARY);
        UIManager.put("Table.alternateRowColor", BG_SURFACE);
        UIManager.put("Table.gridColor", BORDER);
        UIManager.put("Table.selectionBackground", new Color(37, 99, 235));
        UIManager.put("Table.selectionForeground", Color.WHITE);
        UIManager.put("ScrollPane.background", BG_BASE);
        UIManager.put("Viewport.background", BG_BASE);
        UIManager.put("ToolTip.background", BG_ELEVATED);
        UIManager.put("ToolTip.foreground", TEXT_PRIMARY);
        UIManager.put("ToolTip.border", BorderFactory.createLineBorder(BORDER));
        UIManager.put("PopupMenu.background", BG_ELEVATED);
        UIManager.put("PopupMenu.border", BorderFactory.createLineBorder(BORDER));
        UIManager.put("MenuItem.background", BG_ELEVATED);
        UIManager.put("MenuItem.foreground", TEXT_PRIMARY);
    }

    public static JButton createButton(String text, Color bgColor, boolean ghost) {
        JButton button = new JButton(text) {
            private boolean hovered = false;
            {
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) { hovered = true; repaint(); }
                    @Override public void mouseExited(MouseEvent e) { hovered = false; repaint(); }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                Color base = getBackground() != null ? getBackground() : bgColor;

                if (!isEnabled()) {
                    g2.setColor(new Color(22, 25, 34));
                    g2.fillRoundRect(0, 0, w, h, 8, 8);
                    g2.setColor(new Color(38, 44, 58));
                    g2.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);
                    setForeground(TEXT_MUTED);
                } else if (ghost) {
                    g2.setColor(hovered ? BG_HOVER : base);
                    g2.fillRoundRect(0, 0, w, h, 8, 8);
                    g2.setColor(hovered ? new Color(75, 89, 120) : BORDER);
                    g2.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);
                    setForeground(TEXT_PRIMARY);
                } else {
                    g2.setColor(hovered ? shift(base, 18) : base);
                    g2.fillRoundRect(0, 0, w, h, 8, 8);
                    setForeground(Color.WHITE);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };

        button.setBackground(bgColor);
        button.setForeground(ghost ? TEXT_PRIMARY : Color.WHITE);
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setBorder(new EmptyBorder(7, 14, 7, 14));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return button;
    }

    public static JButton createDangerButton(String text) {
        Color normalBg = new Color(46, 22, 30);
        Color normalBorder = new Color(110, 42, 60);
        Color normalFg = new Color(253, 164, 175);
        Color hoverBg = new Color(185, 28, 56);

        JButton button = new JButton(text) {
            private boolean hovered = false;
            {
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) { hovered = true; repaint(); }
                    @Override public void mouseExited(MouseEvent e) { hovered = false; repaint(); }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                if (!isEnabled()) {
                    g2.setColor(new Color(26, 28, 36));
                    g2.fillRoundRect(0, 0, w, h, 8, 8);
                    g2.setColor(BORDER);
                    g2.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);
                    setForeground(TEXT_MUTED);
                } else {
                    g2.setColor(hovered ? hoverBg : normalBg);
                    g2.fillRoundRect(0, 0, w, h, 8, 8);
                    g2.setColor(hovered ? hoverBg.brighter() : normalBorder);
                    g2.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);
                    setForeground(hovered ? Color.WHITE : normalFg);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };

        button.setForeground(normalFg);
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setBorder(new EmptyBorder(7, 14, 7, 14));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return button;
    }

    public static boolean showConfirmDelete(Component owner, String title, String message, String confirmLabel) {
        Window win = owner instanceof Window ? (Window) owner : SwingUtilities.getWindowAncestor(owner);
        final boolean[] confirmed = {false};

        JDialog dialog = new JDialog(win, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        try {
            dialog.setBackground(new Color(0, 0, 0, 0));
            dialog.getRootPane().setOpaque(false);
        } catch (UnsupportedOperationException ignored) {
        }

        JPanel root = createRoundedDialogCard(new Color(225, 29, 72), true, title, message);
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);

        JButton cancelBtn = createButton("Cancel", BG_ELEVATED, true);
        cancelBtn.addActionListener(e -> dialog.dispose());

        JButton confirmBtn = createDangerButton(confirmLabel);
        confirmBtn.addActionListener(e -> {
            confirmed[0] = true;
            dialog.dispose();
        });

        footer.add(cancelBtn);
        footer.add(confirmBtn);
        root.add(footer, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setLocationRelativeTo(win);
        dialog.setVisible(true);
        return confirmed[0];
    }

    public static void showInfoDialog(Component owner, String title, String message, boolean isError) {
        Window win = owner instanceof Window ? (Window) owner : SwingUtilities.getWindowAncestor(owner);
        JDialog dialog = new JDialog(win, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        try {
            dialog.setBackground(new Color(0, 0, 0, 0));
            dialog.getRootPane().setOpaque(false);
        } catch (UnsupportedOperationException ignored) {
        }

        Color accent = isError ? ACCENT_RED : ACCENT_BLUE;
        JPanel root = createRoundedDialogCard(accent, isError, title, message);
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        footer.setOpaque(false);

        JButton okBtn = createButton("OK", ACCENT_BLUE, false);
        okBtn.addActionListener(e -> dialog.dispose());
        footer.add(okBtn);
        root.add(footer, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setLocationRelativeTo(win);
        dialog.setVisible(true);
    }

    private static JPanel createRoundedDialogCard(Color accent, boolean isAlert, String title, String message) {
        JPanel card = new JPanel(new BorderLayout(0, 16)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(BG_SURFACE);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g2.setColor(new Color(55, 65, 88));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g2.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(20, 22, 18, 22));
        card.setMinimumSize(new Dimension(420, 165));

        JPanel body = new JPanel(new BorderLayout(14, 0));
        body.setOpaque(false);

        JComponent icon = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 36));
                g2.fillOval(0, 0, 38, 38);
                g2.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 120));
                g2.drawOval(0, 0, 37, 37);
                g2.setColor(isAlert ? new Color(253, 164, 175) : ACCENT_BLUE);
                g2.setFont(new Font("Segoe UI", Font.BOLD, 18));
                String sym = isAlert ? "!" : "i";
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(sym, (38 - fm.stringWidth(sym)) / 2, 25);
                g2.dispose();
            }
        };
        icon.setPreferredSize(new Dimension(38, 38));

        JPanel iconWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
        iconWrap.setOpaque(false);
        iconWrap.add(icon);

        JPanel textCol = new JPanel(new BorderLayout(0, 6));
        textCol.setOpaque(false);

        JLabel titleLbl = new JLabel(title);
        titleLbl.setFont(new Font("Segoe UI", Font.BOLD, 15));
        titleLbl.setForeground(TEXT_PRIMARY);

        String safeMsg = message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
        JLabel msgLbl = new JLabel("<html><body style='width:295px'>" + safeMsg + "</body></html>");
        msgLbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        msgLbl.setForeground(TEXT_SECONDARY);

        textCol.add(titleLbl, BorderLayout.NORTH);
        textCol.add(msgLbl, BorderLayout.CENTER);

        body.add(iconWrap, BorderLayout.WEST);
        body.add(textCol, BorderLayout.CENTER);
        card.add(body, BorderLayout.CENTER);
        return card;
    }

    public static JPanel createSegmentedGroup(JButton... buttons) {
        JPanel track = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 3)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(BG_BASE);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                g2.setColor(BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g2.dispose();
            }
        };
        track.setOpaque(false);
        for (JButton b : buttons) {
            b.setBorder(new EmptyBorder(5, 12, 5, 12));
            track.add(b);
        }
        return track;
    }

    public static void copyToClipboard(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
    }

    public static void showInExplorer(Path path) {
        if (path == null) return;
        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("win")) {
                new ProcessBuilder("explorer.exe", "/select,", path.toAbsolutePath().toString()).start();
                return;
            }
            File dir = java.nio.file.Files.isDirectory(path) ? path.toFile() : path.getParent().toFile();
            if (dir != null && dir.exists()) {
                Desktop.getDesktop().open(dir);
            }
        } catch (Exception ignored) {
        }
    }

    public static void openWithSystemApp(Path path) {
        if (path == null) return;
        try {
            Desktop.getDesktop().open(path.toFile());
        } catch (Exception ignored) {
        }
    }

    private static Color shift(Color c, int delta) {
        int r = Math.max(0, Math.min(255, c.getRed() + delta));
        int g = Math.max(0, Math.min(255, c.getGreen() + delta));
        int b = Math.max(0, Math.min(255, c.getBlue() + delta));
        return new Color(r, g, b);
    }

    public static void styleScrollPane(JScrollPane scrollPane, Color bg) {
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setBackground(bg);
        scrollPane.getViewport().setBackground(bg);
        scrollPane.getVerticalScrollBar().setUI(new DarkScrollBarUI());
        scrollPane.getHorizontalScrollBar().setUI(new DarkScrollBarUI());
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
    }

    public static void styleTable(JTable table) {
        table.setRowHeight(28);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(false);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setGridColor(BORDER);
        table.setBackground(BG_BASE);
        table.setForeground(TEXT_PRIMARY);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        table.setFillsViewportHeight(true);

        table.getTableHeader().setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object val, boolean sel, boolean foc, int r, int c) {
                JLabel lbl = new JLabel(val == null ? "" : val.toString());
                lbl.setOpaque(true);
                lbl.setBackground(BG_SURFACE);
                lbl.setForeground(TEXT_SECONDARY);
                lbl.setFont(new Font("Segoe UI", Font.BOLD, 11));
                lbl.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER),
                        new EmptyBorder(6, 10, 6, 10)
                ));
                return lbl;
            }
        });
    }

    private static class DarkScrollBarUI extends BasicScrollBarUI {
        @Override
        protected void configureScrollBarColors() {
            thumbColor = new Color(58, 67, 89);
            trackColor = BG_SURFACE;
        }

        @Override
        protected JButton createDecreaseButton(int orientation) { return zeroButton(); }

        @Override
        protected JButton createIncreaseButton(int orientation) { return zeroButton(); }

        private JButton zeroButton() {
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            return b;
        }

        @Override
        protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
            g.setColor(BG_SURFACE);
            g.fillRect(r.x, r.y, r.width, r.height);
        }

        @Override
        protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
            if (r.isEmpty() || !scrollbar.isEnabled()) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(isDragging ? ACCENT_BLUE : thumbColor);
            g2.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 6, 6);
            g2.dispose();
        }
    }
}
