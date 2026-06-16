package com.monitor;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Path2D;

/**
 * Custom Swing panel that draws a 60-second rolling line chart
 * showing download (green) and upload (orange) speeds.
 */
public class ChartPanel extends JPanel {

    private static final Color COLOR_BG        = new Color(15, 17, 23);
    private static final Color COLOR_GRID      = new Color(40, 45, 58);
    private static final Color COLOR_DOWN      = new Color(0, 210, 120);    // green
    private static final Color COLOR_UP        = new Color(255, 140, 0);    // orange
    private static final Color COLOR_DOWN_FILL = new Color(0, 210, 120, 40);
    private static final Color COLOR_UP_FILL   = new Color(255, 140, 0, 30);
    private static final Color COLOR_LABEL     = new Color(130, 140, 160);
    private static final Color COLOR_AXIS      = new Color(60, 68, 85);

    private static final int PADDING_LEFT   = 55;
    private static final int PADDING_RIGHT  = 15;
    private static final int PADDING_TOP    = 15;
    private static final int PADDING_BOTTOM = 30;
    private static final int GRID_LINES     = 4;

    private double[] downHistory = new double[BandwidthMonitor.HISTORY_SIZE];
    private double[] upHistory   = new double[BandwidthMonitor.HISTORY_SIZE];
    private double   peakMbps    = 1.0;   // dynamic Y-axis ceiling

    public ChartPanel() {
        setBackground(COLOR_BG);
        setPreferredSize(new Dimension(700, 220));
    }

    /** Called from the sampling thread via SwingUtilities.invokeLater */
    public void updateData(double[] downHistory, double[] upHistory) {
        this.downHistory = downHistory;
        this.upHistory   = upHistory;

        // Recalculate peak for Y-axis scaling
        double max = 1.0;
        for (double v : downHistory) if (v > max) max = v;
        for (double v : upHistory)   if (v > max) max = v;
        // Round up to a nice ceiling
        this.peakMbps = niceMax(max);

        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int w = getWidth();
        int h = getHeight();
        int chartW = w - PADDING_LEFT - PADDING_RIGHT;
        int chartH = h - PADDING_TOP  - PADDING_BOTTOM;

        drawGrid(g2, chartW, chartH);
        drawFill(g2, downHistory, COLOR_DOWN_FILL, chartW, chartH);
        drawFill(g2, upHistory,   COLOR_UP_FILL,   chartW, chartH);
        drawLine(g2, downHistory, COLOR_DOWN, chartW, chartH);
        drawLine(g2, upHistory,   COLOR_UP,   chartW, chartH);
        drawAxes(g2, w, h, chartW, chartH);
        drawLegend(g2, w, h);
    }

    // ---------------------------------------------------------------
    // Drawing helpers
    // ---------------------------------------------------------------

    private void drawGrid(Graphics2D g2, int chartW, int chartH) {
        g2.setColor(COLOR_GRID);
        g2.setStroke(new BasicStroke(1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL,
                0, new float[]{4, 4}, 0));

        for (int i = 0; i <= GRID_LINES; i++) {
            int y = PADDING_TOP + (int)((double) i / GRID_LINES * chartH);
            g2.drawLine(PADDING_LEFT, y, PADDING_LEFT + chartW, y);
        }

        // vertical grid every 10 seconds
        int samples = BandwidthMonitor.HISTORY_SIZE;
        for (int i = 0; i <= samples; i += 10) {
            int x = PADDING_LEFT + (int)((double) i / samples * chartW);
            g2.drawLine(x, PADDING_TOP, x, PADDING_TOP + chartH);
        }
        g2.setStroke(new BasicStroke(1));
    }

    private void drawFill(Graphics2D g2, double[] data, Color fillColor, int chartW, int chartH) {
        int n = data.length;
        Path2D path = new Path2D.Double();
        // Start at bottom-left
        path.moveTo(PADDING_LEFT, PADDING_TOP + chartH);

        for (int i = 0; i < n; i++) {
            int   x = PADDING_LEFT + (int)((double) i / (n - 1) * chartW);
            double v = Math.min(data[i], peakMbps);
            int   y = PADDING_TOP + chartH - (int)(v / peakMbps * chartH);
            path.lineTo(x, y);
        }
        // Close at bottom-right
        path.lineTo(PADDING_LEFT + chartW, PADDING_TOP + chartH);
        path.closePath();

        g2.setColor(fillColor);
        g2.fill(path);
    }

    private void drawLine(Graphics2D g2, double[] data, Color lineColor, int chartW, int chartH) {
        int n = data.length;
        g2.setColor(lineColor);
        g2.setStroke(new BasicStroke(2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

        Path2D path = new Path2D.Double();
        boolean first = true;
        for (int i = 0; i < n; i++) {
            int    x = PADDING_LEFT + (int)((double) i / (n - 1) * chartW);
            double v = Math.min(data[i], peakMbps);
            int    y = PADDING_TOP + chartH - (int)(v / peakMbps * chartH);
            if (first) { path.moveTo(x, y); first = false; }
            else          path.lineTo(x, y);
        }
        g2.draw(path);
        g2.setStroke(new BasicStroke(1));
    }

    private void drawAxes(Graphics2D g2, int w, int h, int chartW, int chartH) {
        g2.setColor(COLOR_AXIS);
        // Y-axis
        g2.drawLine(PADDING_LEFT, PADDING_TOP, PADDING_LEFT, PADDING_TOP + chartH);
        // X-axis
        g2.drawLine(PADDING_LEFT, PADDING_TOP + chartH, PADDING_LEFT + chartW, PADDING_TOP + chartH);

        // Y-axis labels
        g2.setColor(COLOR_LABEL);
        g2.setFont(new Font("Monospaced", Font.PLAIN, 10));
        FontMetrics fm = g2.getFontMetrics();

        for (int i = 0; i <= GRID_LINES; i++) {
            double val = peakMbps * (1.0 - (double) i / GRID_LINES);
            String label = String.format("%.1f", val);
            int y = PADDING_TOP + (int)((double) i / GRID_LINES * chartH);
            int labelW = fm.stringWidth(label);
            g2.drawString(label, PADDING_LEFT - labelW - 5, y + fm.getAscent() / 2);
        }

        // X-axis labels (seconds)
        int samples = BandwidthMonitor.HISTORY_SIZE;
        for (int i = 0; i <= samples; i += 10) {
            int x = PADDING_LEFT + (int)((double) i / samples * chartW);
            int sec = -(samples - i);
            String label = sec == 0 ? "now" : sec + "s";
            int labelW = fm.stringWidth(label);
            g2.drawString(label, x - labelW / 2, PADDING_TOP + chartH + 16);
        }

        // Y-axis unit label
        g2.setFont(new Font("SansSerif", Font.PLAIN, 10));
        g2.setColor(COLOR_LABEL);
        g2.drawString("Mbps", 2, PADDING_TOP + 10);
    }

    private void drawLegend(Graphics2D g2, int w, int h) {
        int lx = PADDING_LEFT + 8;
        int ly = PADDING_TOP + 8;

        g2.setFont(new Font("SansSerif", Font.BOLD, 11));
        FontMetrics fm = g2.getFontMetrics();

        // Download
        g2.setColor(COLOR_DOWN);
        g2.fillRect(lx, ly, 12, 12);
        g2.setColor(COLOR_LABEL);
        g2.drawString("Download", lx + 16, ly + fm.getAscent());

        // Upload
        lx += 16 + fm.stringWidth("Download") + 14;
        g2.setColor(COLOR_UP);
        g2.fillRect(lx, ly, 12, 12);
        g2.setColor(COLOR_LABEL);
        g2.drawString("Upload", lx + 16, ly + fm.getAscent());
    }

    // ---------------------------------------------------------------
    // Y-axis ceiling rounding
    // ---------------------------------------------------------------
    private double niceMax(double raw) {
        if (raw <= 1)   return 1;
        if (raw <= 5)   return 5;
        if (raw <= 10)  return 10;
        if (raw <= 25)  return 25;
        if (raw <= 50)  return 50;
        if (raw <= 100) return 100;
        if (raw <= 250) return 250;
        if (raw <= 500) return 500;
        return 1000;
    }
}
