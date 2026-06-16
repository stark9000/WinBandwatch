package com.monitor;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * Main Swing UI for the Windows JNI Bandwidth Monitor.
 *
 * Run with: java -Djava.library.path=lib -cp bin com.monitor.Main
 */
public class Main extends JFrame implements BandwidthMonitor.Listener {

    // ---------------------------------------------------------------
    // Colors / fonts
    // ---------------------------------------------------------------
    private static final Color C_BG = new Color(15, 17, 23);
    private static final Color C_PANEL = new Color(22, 26, 34);
    private static final Color C_BORDER = new Color(40, 45, 58);
    private static final Color C_TEXT = new Color(220, 225, 235);
    private static final Color C_MUTED = new Color(110, 120, 140);
    private static final Color C_DOWN = new Color(0, 210, 120);
    private static final Color C_UP = new Color(255, 140, 0);
    private static final Color C_ACCENT = new Color(80, 140, 255);
    private static final Color C_ERROR = new Color(255, 80, 80);

    private static final Font FONT_TITLE = new Font("SansSerif", Font.BOLD, 13);
    private static final Font FONT_SPEED = new Font("Monospaced", Font.BOLD, 28);
    private static final Font FONT_LABEL = new Font("SansSerif", Font.PLAIN, 11);
    private static final Font FONT_TOTAL = new Font("Monospaced", Font.PLAIN, 12);

    // ---------------------------------------------------------------
    // Components
    // ---------------------------------------------------------------
    private JComboBox<AdapterInfo> adapterCombo;
    private JButton startStopBtn;
    private JLabel downSpeedLabel;
    private JLabel upSpeedLabel;
    private JLabel downTotalLabel;
    private JLabel upTotalLabel;
    private JLabel statusLabel;
    private ChartPanel chartPanel;

    // ---------------------------------------------------------------
    // Logic
    // ---------------------------------------------------------------
    private NativeBridge bridge;
    private BandwidthMonitor monitor;
    private boolean monitoring = false;

    // ---------------------------------------------------------------
    // Constructor
    // ---------------------------------------------------------------
    public Main() {
        super("Bandwidth Monitor");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);

        initBridge();
        buildUI();
        populateAdapters();

        pack();
        setLocationRelativeTo(null);
        setVisible(true);
    }

    // ---------------------------------------------------------------
    // JNI bridge init
    // ---------------------------------------------------------------
    private void initBridge() {
        try {
            bridge = new NativeBridge();
            monitor = new BandwidthMonitor(bridge);
            monitor.addListener(this);
        } catch (UnsatisfiedLinkError e) {
            JOptionPane.showMessageDialog(null,
                    "Could not load bandwidth.dll\n\n"
                    + "Make sure bandwidth.dll is in the lib/ folder and run:\n"
                    + "  java -Djava.library.path=lib -cp bin com.monitor.Main\n\n"
                    + "Error: " + e.getMessage(),
                    "Native Library Error", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }
    }

    // ---------------------------------------------------------------
    // UI construction
    // ---------------------------------------------------------------
    private void buildUI() {
        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(C_BG);
        root.setBorder(new EmptyBorder(12, 12, 12, 12));

        root.add(buildTopBar(), BorderLayout.NORTH);
        root.add(buildSpeedPanel(), BorderLayout.CENTER);
        root.add(buildChartArea(), BorderLayout.SOUTH);

        setContentPane(root);
    }

    /**
     * Top bar: title, adapter selector, start/stop button
     */
    private JPanel buildTopBar() {
        JPanel p = new JPanel(new BorderLayout(10, 0));
        p.setBackground(C_BG);
        p.setBorder(new EmptyBorder(0, 0, 10, 0));

        // Title
        JLabel title = new JLabel("  Bandwidth Monitor");
        title.setFont(FONT_TITLE);
        title.setForeground(C_ACCENT);
        p.add(title, BorderLayout.WEST);

        // Adapter + button
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setBackground(C_BG);

        adapterCombo = new JComboBox<>();
        adapterCombo.setBackground(C_PANEL);
        adapterCombo.setForeground(C_TEXT);
        adapterCombo.setPreferredSize(new Dimension(320, 28));
        adapterCombo.setFont(FONT_LABEL);

        startStopBtn = new JButton("Start");
        styleButton(startStopBtn, C_ACCENT);
        startStopBtn.addActionListener(e -> toggleMonitoring());

        right.add(new JLabel("Adapter:") {
            {
                setForeground(C_MUTED);
                setFont(FONT_LABEL);
            }
        });
        right.add(adapterCombo);
        right.add(startStopBtn);
        p.add(right, BorderLayout.EAST);

        return p;
    }

    /**
     * Speed readout panel: down + up side by side
     */
    private JPanel buildSpeedPanel() {
        JPanel p = new JPanel(new GridLayout(1, 2, 10, 0));
        p.setBackground(C_BG);
        p.setBorder(new EmptyBorder(0, 0, 10, 0));

        p.add(buildSpeedCard("DOWNLOAD ↓", C_DOWN, true));
        p.add(buildSpeedCard("UPLOAD ↑", C_UP, false));

        return p;
    }

    private JPanel buildSpeedCard(String label, Color accent, boolean isDown) {
        JPanel card = new JPanel(new BorderLayout(0, 4));
        card.setBackground(C_PANEL);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(C_BORDER, 1),
                new EmptyBorder(14, 18, 14, 18)
        ));

        JLabel lbl = new JLabel(label);
        lbl.setFont(FONT_LABEL);
        lbl.setForeground(accent);

        JLabel speedLbl = new JLabel("-- Mbps");
        speedLbl.setFont(FONT_SPEED);
        speedLbl.setForeground(C_TEXT);

        JLabel totalLbl = new JLabel("Session: --");
        totalLbl.setFont(FONT_TOTAL);
        totalLbl.setForeground(C_MUTED);

        if (isDown) {
            downSpeedLabel = speedLbl;
            downTotalLabel = totalLbl;
        } else {
            upSpeedLabel = speedLbl;
            upTotalLabel = totalLbl;
        }

        card.add(lbl, BorderLayout.NORTH);
        card.add(speedLbl, BorderLayout.CENTER);
        card.add(totalLbl, BorderLayout.SOUTH);
        return card;
    }

    /**
     * Chart area with status bar below
     */
    private JPanel buildChartArea() {
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(C_BG);

        // Chart wrapper
        JPanel chartWrapper = new JPanel(new BorderLayout());
        chartWrapper.setBackground(C_PANEL);
        chartWrapper.setBorder(BorderFactory.createLineBorder(C_BORDER, 1));
        chartPanel = new ChartPanel();
        chartWrapper.add(chartPanel, BorderLayout.CENTER);
        p.add(chartWrapper, BorderLayout.CENTER);

        // Status bar
        statusLabel = new JLabel("  Select an adapter and click Start.");
        statusLabel.setFont(FONT_LABEL);
        statusLabel.setForeground(C_MUTED);
        statusLabel.setBorder(new EmptyBorder(4, 0, 0, 0));
        p.add(statusLabel, BorderLayout.SOUTH);

        return p;
    }

    // ---------------------------------------------------------------
    // Adapter population
    // ---------------------------------------------------------------
    private void populateAdapters() {
        try {
            String[][] raw = bridge.getAdapters();
            if (raw == null || raw.length == 0) {
                statusLabel.setText("  No adapters found.");
                return;
            }
            for (String[] a : raw) {
                // a = { name, description, macAddress, typeInt }
                int type = 0;
                try {
                    type = Integer.parseInt(a[3]);
                } catch (Exception ignored) {
                }
                adapterCombo.addItem(new AdapterInfo(a[0], a[1], a[2], type));
            }
        } catch (Exception e) {
            statusLabel.setText("  Error listing adapters: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------
    // Start / Stop
    // ---------------------------------------------------------------
    private void toggleMonitoring() {
        if (!monitoring) {
            AdapterInfo ai = (AdapterInfo) adapterCombo.getSelectedItem();
            if (ai == null) {
                statusLabel.setText("  No adapter selected.");
                return;
            }

            monitor.start(ai.getName());
            monitoring = true;
            startStopBtn.setText("Stop");
            styleButton(startStopBtn, C_ERROR);
            adapterCombo.setEnabled(false);
            statusLabel.setText("  Monitoring: " + ai.getDescription());
        } else {
            monitor.stop();
            monitoring = false;
            startStopBtn.setText("Start");
            styleButton(startStopBtn, C_ACCENT);
            adapterCombo.setEnabled(true);
            statusLabel.setText("  Stopped.");
            downSpeedLabel.setText("-- Mbps");
            upSpeedLabel.setText("-- Mbps");
        }
    }

    // ---------------------------------------------------------------
    // BandwidthMonitor.Listener
    // ---------------------------------------------------------------
    @Override
    public void onSample(final BandwidthSample s,
            final double[] downH,
            final double[] upH) {
        SwingUtilities.invokeLater(() -> {
            downSpeedLabel.setText(BandwidthSample.formatMbps(s.mbpsDown));
            upSpeedLabel.setText(BandwidthSample.formatMbps(s.mbpsUp));
            downTotalLabel.setText("Session: " + BandwidthSample.formatBytes(s.sessionBytesIn));
            upTotalLabel.setText("Session:  " + BandwidthSample.formatBytes(s.sessionBytesOut));
            chartPanel.updateData(downH, upH);
        });
    }

    @Override
    public void onError(final String message) {
        SwingUtilities.invokeLater(() -> {
            statusLabel.setForeground(C_ERROR);
            statusLabel.setText("  Error: " + message);
            monitor.stop();
            monitoring = false;
            startStopBtn.setText("Start");
            styleButton(startStopBtn, C_ACCENT);
            adapterCombo.setEnabled(true);
        });
    }

    // ---------------------------------------------------------------
    // Style helper
    // ---------------------------------------------------------------
    private void styleButton(JButton btn, Color bg) {
        btn.setBackground(bg);
        btn.setForeground(Color.WHITE);
        btn.setFont(new Font("SansSerif", Font.BOLD, 12));
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setPreferredSize(new Dimension(75, 28));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    // ---------------------------------------------------------------
    // Entry point
    // ---------------------------------------------------------------
    public static void main(String[] args) {
        // Flat dark look
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }

        SwingUtilities.invokeLater(Main::new);
    }
}
