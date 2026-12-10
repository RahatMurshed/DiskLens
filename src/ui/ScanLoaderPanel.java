package ui;

import util.DiskUtils;

import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.*;
import java.awt.geom.Arc2D;

public class ScanLoaderPanel extends JPanel {

    private final boolean compact;
    private final Timer animTimer;
    private double angle = 0;
    private double pulsePhase = 0;

    private String title = "Scanning Storage...";
    private String[] stages = {"1. Indexing", "2. Categorizing", "3. Mapping"};
    private int activeStage = 0;
    private boolean parallelMode = false;
    private int percent = -1;
    private int displayPercent = 0;
    private String primaryStat = "0 files";
    private String secondaryStat = "0 B";
    private String currentDetail = "Starting...";

    public ScanLoaderPanel(boolean compact) {
        this.compact = compact;
        setBackground(DiskUtils.BG_BASE);
        animTimer = new Timer(25, e -> {
            angle = (angle + 5.5) % 360;
            pulsePhase = (pulsePhase + 0.08) % (Math.PI * 2);
            if (percent >= 0 && displayPercent < percent) {
                displayPercent = Math.min(percent, displayPercent + Math.max(1, (percent - displayPercent) / 3));
            }
            repaint();
        });
    }

    public void start(String title, String[] stages, boolean parallelMode) {
        this.title = title;
        this.stages = stages;
        this.parallelMode = parallelMode;
        this.activeStage = 0;
        this.percent = -1;
        this.displayPercent = 0;
        this.primaryStat = "Preparing...";
        this.secondaryStat = "";
        this.currentDetail = "Initializing threads...";
        animTimer.start();
        repaint();
    }

    public void updateProgress(int stageIndex, int percent, String primaryStat, String secondaryStat, String detail) {
        this.activeStage = stageIndex;
        this.percent = percent;
        if (percent == 0) {
            this.displayPercent = 0;
        }
        this.primaryStat = primaryStat;
        this.secondaryStat = secondaryStat;
        this.currentDetail = detail != null ? detail : "";
    }

    public void stop() {
        animTimer.stop();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int w = getWidth();
        int h = getHeight();
        int cx = w / 2;
        int cy = compact ? (int) (h * 0.36) : (int) (h * 0.39);
        int ringR = compact ? 52 : 70;

        // Soft pulsing ambient glow behind spinner
        float pulse = (float) (0.5 + 0.5 * Math.sin(pulsePhase));
        int glowR = ringR + 18 + (int) (pulse * 8);
        g2.setColor(new Color(59, 130, 246, (int) (18 + pulse * 16)));
        g2.fillOval(cx - glowR, cy - glowR, glowR * 2, glowR * 2);

        // Outer track ring
        g2.setColor(DiskUtils.BG_ELEVATED);
        g2.setStroke(new BasicStroke(compact ? 6f : 8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.drawOval(cx - ringR, cy - ringR, ringR * 2, ringR * 2);

        // Progress arc (if percentage known) + sweeping accent arc
        if (percent >= 0) {
            int sweep = (int) Math.round(360.0 * displayPercent / 100.0);
            g2.setColor(new Color(59, 130, 246, 95));
            g2.draw(new Arc2D.Double(cx - ringR, cy - ringR, ringR * 2, ringR * 2, 90, -sweep, Arc2D.OPEN));
        }

        // Rotating bright gradient sweep arc
        GradientPaint arcGrad = new GradientPaint(
                cx - ringR, cy - ringR, DiskUtils.ACCENT_BLUE,
                cx + ringR, cy + ringR, DiskUtils.ACCENT_EMERALD
        );
        g2.setPaint(arcGrad);
        g2.setStroke(new BasicStroke(compact ? 6f : 8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(new Arc2D.Double(cx - ringR, cy - ringR, ringR * 2, ringR * 2, -angle, 115, Arc2D.OPEN));

        // Inner counter-rotating subtle ring
        int innerR = ringR - 14;
        g2.setColor(new Color(99, 102, 241, 130));
        g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(new Arc2D.Double(cx - innerR, cy - innerR, innerR * 2, innerR * 2, angle * 1.4, 80, Arc2D.OPEN));
        g2.draw(new Arc2D.Double(cx - innerR, cy - innerR, innerR * 2, innerR * 2, angle * 1.4 + 180, 80, Arc2D.OPEN));

        // Center metric inside the ring
        String centerText = percent >= 0 ? (displayPercent + "%") : secondaryStat;
        if (centerText == null || centerText.isEmpty()) centerText = "...";
        g2.setFont(new Font("Segoe UI", Font.BOLD, compact ? 18 : 24));
        FontMetrics fmCenter = g2.getFontMetrics();
        g2.setColor(DiskUtils.TEXT_PRIMARY);
        g2.drawString(centerText, cx - fmCenter.stringWidth(centerText) / 2, cy + fmCenter.getAscent() / 2 - 2);

        // Title below ring
        int y = cy + ringR + (compact ? 28 : 36);
        g2.setFont(new Font("Segoe UI", Font.BOLD, compact ? 15 : 20));
        FontMetrics fmTitle = g2.getFontMetrics();
        g2.setColor(DiskUtils.TEXT_PRIMARY);
        g2.drawString(title, cx - fmTitle.stringWidth(title) / 2, y);

        // Stage stepper pills
        y += compact ? 22 : 28;
        drawStageStepper(g2, cx, y);

        // Live counters pill
        y += compact ? 38 : 46;
        String statsLine = secondaryStat.isEmpty() ? primaryStat : (primaryStat + "   \u2022   " + secondaryStat);
        g2.setFont(new Font("Segoe UI", Font.BOLD, compact ? 12 : 13));
        FontMetrics fmStats = g2.getFontMetrics();
        int pillW = Math.min(w - 32, fmStats.stringWidth(statsLine) + 32);
        int pillH = 30;
        g2.setColor(DiskUtils.BG_SURFACE);
        g2.fillRoundRect(cx - pillW / 2, y, pillW, pillH, 15, 15);
        g2.setColor(DiskUtils.BORDER);
        g2.drawRoundRect(cx - pillW / 2, y, pillW, pillH, 15, 15);
        g2.setColor(DiskUtils.ACCENT_EMERALD);
        g2.drawString(statsLine, cx - fmStats.stringWidth(statsLine) / 2, y + 20);

        // Live path / file subtitle
        y += 48;
        g2.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        FontMetrics fmDet = g2.getFontMetrics();
        String trimmed = trimPath(currentDetail, fmDet, Math.max(120, w - 60));
        g2.setColor(DiskUtils.TEXT_MUTED);
        g2.drawString(trimmed, cx - fmDet.stringWidth(trimmed) / 2, y);

        g2.dispose();
    }

    private void drawStageStepper(Graphics2D g2, int cx, int y) {
        Font f = new Font("Segoe UI", Font.BOLD, compact ? 10 : 11);
        g2.setFont(f);
        FontMetrics fm = g2.getFontMetrics();

        int gap = compact ? 6 : 10;
        int totalW = 0;
        int[] widths = new int[stages.length];
        for (int i = 0; i < stages.length; i++) {
            widths[i] = fm.stringWidth(stages[i]) + (compact ? 16 : 22);
            totalW += widths[i] + (i < stages.length - 1 ? gap : 0);
        }

        int x = cx - totalW / 2;
        for (int i = 0; i < stages.length; i++) {
            boolean done = i < activeStage || percent == 100;
            boolean active = (i == activeStage && percent < 100)
                    || (parallelMode && activeStage == 0 && i == 1 && percent < 100);

            Color bg = done ? new Color(16, 185, 129, 32)
                    : (active ? new Color(59, 130, 246, 40) : DiskUtils.BG_SURFACE);
            Color border = done ? DiskUtils.ACCENT_EMERALD
                    : (active ? DiskUtils.ACCENT_BLUE : DiskUtils.BORDER);
            Color fg = done ? DiskUtils.ACCENT_EMERALD
                    : (active ? DiskUtils.TEXT_PRIMARY : DiskUtils.TEXT_MUTED);

            g2.setColor(bg);
            g2.fillRoundRect(x, y, widths[i], 24, 12, 12);
            g2.setColor(border);
            g2.drawRoundRect(x, y, widths[i], 24, 12, 12);

            g2.setColor(fg);
            g2.drawString(stages[i], x + (widths[i] - fm.stringWidth(stages[i])) / 2, y + 16);
            x += widths[i] + gap;
        }
    }

    private String trimPath(String text, FontMetrics fm, int maxW) {
        if (fm.stringWidth(text) <= maxW) return text;
        String dots = "...";
        int limit = maxW - fm.stringWidth(dots);
        if (limit <= 0) return "";
        int len = text.length();
        while (len > 0 && fm.stringWidth(text.substring(0, len)) > limit) {
            len--;
        }
        return text.substring(0, len) + dots;
    }
}
