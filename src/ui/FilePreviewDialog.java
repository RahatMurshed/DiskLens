package ui;

import model.FileLeaf;
import model.FileNode.FileCategory;
import util.DiskUtils;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.function.Consumer;

public class FilePreviewDialog extends JDialog {

    public FilePreviewDialog(JFrame owner, FileLeaf fileLeaf, Consumer<FileLeaf> onDeleteRequested) {
        super(owner, fileLeaf.getName(), true);
        setSize(640, 480);
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout());
        getContentPane().setBackground(DiskUtils.BG_BASE);

        // Header bar
        JPanel header = new JPanel(new BorderLayout(10, 0));
        header.setBackground(DiskUtils.BG_SURFACE);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DiskUtils.BORDER),
                new EmptyBorder(12, 16, 12, 16)
        ));

        JLabel title = new JLabel(fileLeaf.getName());
        title.setFont(new Font("Segoe UI", Font.BOLD, 15));
        title.setForeground(DiskUtils.TEXT_PRIMARY);

        JLabel badge = new JLabel(fileLeaf.getCategory().getLabel() + "  \u2022  " + DiskUtils.formatSize(fileLeaf.getSize()));
        badge.setFont(new Font("Segoe UI", Font.BOLD, 12));
        badge.setForeground(fileLeaf.getCategory().getColor());

        header.add(title, BorderLayout.CENTER);
        header.add(badge, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        // Center preview content
        JComponent previewBody = buildPreviewBody(fileLeaf);
        add(previewBody, BorderLayout.CENTER);

        // Bottom path + action buttons
        JPanel footer = new JPanel(new BorderLayout(0, 8));
        footer.setBackground(DiskUtils.BG_SURFACE);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DiskUtils.BORDER),
                new EmptyBorder(10, 16, 12, 16)
        ));

        JLabel pathLbl = new JLabel(fileLeaf.getPath().toString());
        pathLbl.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        pathLbl.setForeground(DiskUtils.TEXT_MUTED);
        footer.add(pathLbl, BorderLayout.NORTH);

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btnRow.setOpaque(false);

        JButton copyBtn = DiskUtils.createButton("Copy Path", DiskUtils.BG_ELEVATED, true);
        copyBtn.addActionListener(e -> {
            DiskUtils.copyToClipboard(fileLeaf.getPath().toString());
            copyBtn.setText("Copied!");
        });

        JButton explorerBtn = DiskUtils.createButton("Show in Explorer", DiskUtils.BG_ELEVATED, true);
        explorerBtn.addActionListener(e -> DiskUtils.showInExplorer(fileLeaf.getPath()));

        JButton openBtn = DiskUtils.createButton("Open File", DiskUtils.ACCENT_BLUE, false);
        openBtn.addActionListener(e -> DiskUtils.openWithSystemApp(fileLeaf.getPath()));

        JButton deleteBtn = DiskUtils.createDangerButton("Delete");
        deleteBtn.addActionListener(e -> {
            dispose();
            if (onDeleteRequested != null) {
                onDeleteRequested.accept(fileLeaf);
            }
        });

        btnRow.add(copyBtn);
        btnRow.add(explorerBtn);
        btnRow.add(openBtn);
        btnRow.add(deleteBtn);
        footer.add(btnRow, BorderLayout.SOUTH);

        add(footer, BorderLayout.SOUTH);
    }

    private JComponent buildPreviewBody(FileLeaf fileLeaf) {
        Path p = fileLeaf.getPath();
        FileCategory cat = fileLeaf.getCategory();

        if (cat == FileCategory.IMAGE) {
            try {
                BufferedImage img = ImageIO.read(p.toFile());
                if (img != null) {
                    JPanel canvas = new JPanel() {
                        @Override
                        protected void paintComponent(Graphics g) {
                            super.paintComponent(g);
                            Graphics2D g2 = (Graphics2D) g.create();
                            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                            int pad = 16;
                            int availW = Math.max(1, getWidth() - pad * 2);
                            int availH = Math.max(1, getHeight() - pad * 2);
                            double scale = Math.min((double) availW / img.getWidth(), (double) availH / img.getHeight());
                            scale = Math.min(scale, 1.0);
                            int dw = (int) (img.getWidth() * scale);
                            int dh = (int) (img.getHeight() * scale);
                            g2.drawImage(img, (getWidth() - dw) / 2, (getHeight() - dh) / 2, dw, dh, null);
                            g2.dispose();
                        }
                    };
                    canvas.setBackground(DiskUtils.BG_BASE);
                    return canvas;
                }
            } catch (IOException ignored) {
            }
        }

        if (cat == FileCategory.CODE || isPlainTextFile(fileLeaf.getName())) {
            String snippet = readTextSnippet(p);
            if (snippet != null) {
                JTextArea area = new JTextArea(snippet);
                area.setEditable(false);
                area.setBackground(DiskUtils.BG_BASE);
                area.setForeground(DiskUtils.TEXT_PRIMARY);
                area.setFont(new Font("Consolas", Font.PLAIN, 12));
                area.setBorder(new EmptyBorder(12, 14, 12, 14));
                area.setCaretPosition(0);
                JScrollPane scroll = new JScrollPane(area);
                DiskUtils.styleScrollPane(scroll, DiskUtils.BG_BASE);
                return scroll;
            }
        }

        // Metadata card for Video / PDF / Binary files
        JPanel metaPanel = new JPanel(new GridBagLayout());
        metaPanel.setBackground(DiskUtils.BG_BASE);

        JPanel card = new JPanel(new GridLayout(0, 1, 0, 8));
        card.setBackground(DiskUtils.BG_SURFACE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(DiskUtils.BORDER),
                new EmptyBorder(18, 22, 18, 22)
        ));

        String modified = "-";
        try {
            long ts = Files.getLastModifiedTime(p).toMillis();
            modified = new SimpleDateFormat("dd MMM yyyy, hh:mm a").format(new Date(ts));
        } catch (IOException ignored) {
        }

        card.add(makeMetaRow("File Name:", fileLeaf.getName()));
        card.add(makeMetaRow("Category:", cat.getLabel()));
        card.add(makeMetaRow("Size:", DiskUtils.formatSize(fileLeaf.getSize()) + " (" + String.format("%,d", fileLeaf.getSize()) + " bytes)"));
        card.add(makeMetaRow("Last Modified:", modified));
        card.add(makeMetaRow("Folder:", p.getParent() != null ? p.getParent().toString() : p.toString()));

        metaPanel.add(card);
        return metaPanel;
    }

    private JPanel makeMetaRow(String key, String val) {
        JPanel row = new JPanel(new BorderLayout(14, 0));
        row.setOpaque(false);
        JLabel k = new JLabel(key);
        k.setFont(new Font("Segoe UI", Font.BOLD, 12));
        k.setForeground(DiskUtils.TEXT_MUTED);
        JLabel v = new JLabel(val);
        v.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        v.setForeground(DiskUtils.TEXT_PRIMARY);
        row.add(k, BorderLayout.WEST);
        row.add(v, BorderLayout.CENTER);
        return row;
    }

    private boolean isPlainTextFile(String name) {
        String lower = name.toLowerCase();
        return lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".csv") || lower.endsWith(".log") || lower.endsWith(".ini");
    }

    private String readTextSnippet(Path p) {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = Files.newBufferedReader(p)) {
            String line;
            int count = 0;
            while ((line = br.readLine()) != null && count < 120 && sb.length() < 16000) {
                sb.append(line).append('\n');
                count++;
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
