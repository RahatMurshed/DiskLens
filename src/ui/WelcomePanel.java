package ui;

import util.DiskUtils;
import util.DiskUtils.DriveInfo;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

public class WelcomePanel extends JPanel {

    private final Consumer<Path> onScanPath;
    private final Runnable onScanFullPc;
    private final Runnable onBrowseFolder;
    private final JCheckBox fastModeCheck;

    public WelcomePanel(Consumer<Path> onScanPath, Runnable onScanFullPc, Runnable onBrowseFolder) {
        this.onScanPath = onScanPath;
        this.onScanFullPc = onScanFullPc;
        this.onBrowseFolder = onBrowseFolder;

        setLayout(new GridBagLayout());
        setBackground(DiskUtils.BG_BASE);

        JPanel container = new JPanel();
        container.setLayout(new BoxLayout(container, BoxLayout.Y_AXIS));
        container.setOpaque(false);
        container.setMaximumSize(new Dimension(880, 680));
        container.setBorder(new EmptyBorder(24, 32, 24, 32));

        // Hero title
        JLabel title = new JLabel("DiskLens Storage Analyzer");
        title.setFont(new Font("Segoe UI", Font.BOLD, 28));
        title.setForeground(DiskUtils.TEXT_PRIMARY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel subtitle = new JLabel("Choose a drive, scan your entire PC at once, or jump straight into a folder.");
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        subtitle.setForeground(DiskUtils.TEXT_SECONDARY);
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        container.add(title);
        container.add(Box.createVerticalStrut(6));
        container.add(subtitle);
        container.add(Box.createVerticalStrut(22));

        // Primary action row
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        actions.setOpaque(false);
        actions.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton scanPcBtn = DiskUtils.createButton("Scan Full PC (All Drives)", DiskUtils.ACCENT_BLUE, false);
        scanPcBtn.setFont(new Font("Segoe UI", Font.BOLD, 13));
        scanPcBtn.addActionListener(e -> onScanFullPc.run());

        JButton browseBtn = DiskUtils.createButton("Browse Any Folder...", DiskUtils.BG_ELEVATED, true);
        browseBtn.addActionListener(e -> onBrowseFolder.run());

        actions.add(scanPcBtn);
        actions.add(browseBtn);

        String home = System.getProperty("user.home");
        addQuickFolderButton(actions, "Downloads", Path.of(home, "Downloads"));
        addQuickFolderButton(actions, "Documents", Path.of(home, "Documents"));
        addQuickFolderButton(actions, "Desktop", Path.of(home, "Desktop"));
        addQuickFolderButton(actions, "User Home", Path.of(home));

        container.add(actions);
        container.add(Box.createVerticalStrut(12));

        fastModeCheck = new JCheckBox("Fast Mode  (Skip OS & IDE cache bloat — finishes C:\\ & Full PC in seconds)", true);
        fastModeCheck.setOpaque(false);
        fastModeCheck.setForeground(DiskUtils.TEXT_SECONDARY);
        fastModeCheck.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        fastModeCheck.setFocusPainted(false);
        fastModeCheck.setAlignmentX(Component.LEFT_ALIGNMENT);
        container.add(fastModeCheck);
        container.add(Box.createVerticalStrut(22));

        // Drives section header
        JLabel drivesHeading = new JLabel("LOCAL DRIVES");
        drivesHeading.setFont(new Font("Segoe UI", Font.BOLD, 11));
        drivesHeading.setForeground(DiskUtils.TEXT_MUTED);
        drivesHeading.setAlignmentX(Component.LEFT_ALIGNMENT);
        container.add(drivesHeading);
        container.add(Box.createVerticalStrut(10));

        List<DriveInfo> drives = DiskUtils.getSystemDrives();
        int cols = Math.min(3, Math.max(1, drives.size()));
        JPanel drivesGrid = new JPanel(new GridLayout(0, cols, 14, 14));
        drivesGrid.setOpaque(false);
        drivesGrid.setAlignmentX(Component.LEFT_ALIGNMENT);

        for (DriveInfo drive : drives) {
            drivesGrid.add(createDriveCard(drive));
        }

        container.add(drivesGrid);
        add(container);
    }

    private void addQuickFolderButton(JPanel parent, String label, Path target) {
        if (!Files.isDirectory(target)) {
            return;
        }
        JButton btn = DiskUtils.createButton(label, DiskUtils.BG_ELEVATED, true);
        btn.addActionListener(e -> onScanPath.accept(target));
        parent.add(btn);
    }

    private JPanel createDriveCard(DriveInfo drive) {
        double pct = drive.getTotalBytes() > 0
                ? (drive.getUsedBytes() * 100.0) / drive.getTotalBytes()
                : 0;
        Color barColor = pct > 85 ? DiskUtils.ACCENT_RED
                : (pct > 70 ? DiskUtils.ACCENT_AMBER : DiskUtils.ACCENT_BLUE);

        JPanel card = new JPanel(new BorderLayout(0, 10)) {
            private boolean hovered = false;
            {
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) { hovered = true; repaint(); }
                    @Override public void mouseExited(MouseEvent e) { hovered = false; repaint(); }
                    @Override public void mouseClicked(MouseEvent e) { onScanPath.accept(drive.getPath()); }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(hovered ? DiskUtils.BG_HOVER : DiskUtils.BG_SURFACE);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.setColor(hovered ? DiskUtils.ACCENT_BLUE : DiskUtils.BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g2.dispose();
            }
        };

        card.setOpaque(false);
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        card.setBorder(new EmptyBorder(16, 18, 16, 18));
        card.setPreferredSize(new Dimension(250, 124));

        // Top row: drive icon + title
        JPanel top = new JPanel(new BorderLayout(10, 0));
        top.setOpaque(false);

        JPanel driveIcon = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(DiskUtils.BG_ELEVATED);
                g2.fillRoundRect(0, 4, 30, 22, 6, 6);
                g2.setColor(barColor);
                g2.fillOval(21, 18, 5, 5);
                g2.dispose();
            }
        };
        driveIcon.setOpaque(false);
        driveIcon.setPreferredSize(new Dimension(32, 28));

        JLabel nameLbl = new JLabel(drive.getDisplayName());
        nameLbl.setFont(new Font("Segoe UI", Font.BOLD, 14));
        nameLbl.setForeground(DiskUtils.TEXT_PRIMARY);

        JLabel pctLbl = new JLabel(String.format("%.0f%%", pct));
        pctLbl.setFont(new Font("Segoe UI", Font.BOLD, 13));
        pctLbl.setForeground(barColor);

        top.add(driveIcon, BorderLayout.WEST);
        top.add(nameLbl, BorderLayout.CENTER);
        top.add(pctLbl, BorderLayout.EAST);

        // Middle usage bar
        JPanel barPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(DiskUtils.BG_BASE);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                int fillW = (int) Math.round(getWidth() * Math.min(1.0, pct / 100.0));
                if (fillW > 0) {
                    g2.setColor(barColor);
                    g2.fillRoundRect(0, 0, fillW, getHeight(), 6, 6);
                }
                g2.dispose();
            }
        };
        barPanel.setOpaque(false);
        barPanel.setPreferredSize(new Dimension(200, 8));

        // Bottom info row
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setOpaque(false);
        JLabel spaceLbl = new JLabel(DiskUtils.formatSize(drive.getUsedBytes())
                + " used / " + DiskUtils.formatSize(drive.getTotalBytes()));
        spaceLbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        spaceLbl.setForeground(DiskUtils.TEXT_SECONDARY);

        JLabel scanHint = new JLabel("Scan ->");
        scanHint.setFont(new Font("Segoe UI", Font.BOLD, 11));
        scanHint.setForeground(DiskUtils.ACCENT_BLUE);

        bottom.add(spaceLbl, BorderLayout.WEST);
        bottom.add(scanHint, BorderLayout.EAST);

        card.add(top, BorderLayout.NORTH);
        card.add(barPanel, BorderLayout.CENTER);
        card.add(bottom, BorderLayout.SOUTH);
        return card;
    }

    public boolean isFastMode() {
        return fastModeCheck.isSelected();
    }
}
