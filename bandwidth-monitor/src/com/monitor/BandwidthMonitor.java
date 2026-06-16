package com.monitor;

import java.util.ArrayList;
import java.util.List;

/**
 * Sampling engine. Runs on a background thread, polls the JNI bridge
 * every INTERVAL_MS, calculates speeds, and notifies listeners.
 */
public class BandwidthMonitor implements Runnable {

    public static final int INTERVAL_MS  = 1000;   // poll every 1 second
    public static final int HISTORY_SIZE = 60;      // keep 60 seconds of history

    // ---------------------------------------------------------------
    // Listener interface — UI implements this
    // ---------------------------------------------------------------
    public interface Listener {
        void onSample(BandwidthSample sample, double[] downHistory, double[] upHistory);
        void onError(String message);
    }

    // ---------------------------------------------------------------
    // Fields
    // ---------------------------------------------------------------
    private final NativeBridge bridge;
    private final List<Listener> listeners = new ArrayList<>();

    private volatile String  selectedAdapter = null;
    private volatile boolean running         = false;

    // Circular history buffers
    private final double[] downHistory = new double[HISTORY_SIZE];
    private final double[] upHistory   = new double[HISTORY_SIZE];
    private int historyIndex = 0;

    // Session totals
    private long sessionBytesIn  = 0;
    private long sessionBytesOut = 0;
    private BandwidthSample firstSample = null;

    private Thread thread;

    // ---------------------------------------------------------------
    // Constructor
    // ---------------------------------------------------------------
    public BandwidthMonitor(NativeBridge bridge) {
        this.bridge = bridge;
    }

    // ---------------------------------------------------------------
    // Control
    // ---------------------------------------------------------------
    public void addListener(Listener l) { listeners.add(l); }

    public void start(String adapterName) {
        stop();
        this.selectedAdapter  = adapterName;
        this.running          = true;
        this.firstSample      = null;
        this.sessionBytesIn   = 0;
        this.sessionBytesOut  = 0;
        this.historyIndex     = 0;
        clearHistory();

        thread = new Thread(this, "BandwidthSampler");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
            thread = null;
        }
    }

    public void setAdapter(String adapterName) {
        // Called when user switches adapter mid-session
        start(adapterName);
    }

    // ---------------------------------------------------------------
    // Sampling loop
    // ---------------------------------------------------------------
    @Override
    public void run() {
        BandwidthSample previous = null;

        while (running) {
            try {
                long[]  stats = bridge.getAdapterStats(selectedAdapter);
                long    now   = System.currentTimeMillis();

                if (stats == null) {
                    notifyError("Adapter not found: " + selectedAdapter);
                    break;
                }

                BandwidthSample current = new BandwidthSample(stats[0], stats[1], now);

                if (previous != null) {
                    current.calculateSpeed(previous);

                    // Accumulate session totals
                    long deltaIn  = current.bytesIn  - previous.bytesIn;
                    long deltaOut = current.bytesOut - previous.bytesOut;
                    if (deltaIn  > 0) sessionBytesIn  += deltaIn;
                    if (deltaOut > 0) sessionBytesOut += deltaOut;

                    current.sessionBytesIn  = sessionBytesIn;
                    current.sessionBytesOut = sessionBytesOut;

                    // Push into circular history
                    downHistory[historyIndex] = current.mbpsDown;
                    upHistory  [historyIndex] = current.mbpsUp;
                    historyIndex = (historyIndex + 1) % HISTORY_SIZE;

                    notifySample(current);
                }

                previous = current;
                Thread.sleep(INTERVAL_MS);

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                notifyError("Sampling error: " + e.getMessage());
                break;
            }
        }
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------
    private void clearHistory() {
        for (int i = 0; i < HISTORY_SIZE; i++) {
            downHistory[i] = 0;
            upHistory[i]   = 0;
        }
    }

    /**
     * Returns history ordered oldest→newest starting from current index.
     */
    public double[] getOrderedHistory(double[] circular) {
        double[] ordered = new double[HISTORY_SIZE];
        for (int i = 0; i < HISTORY_SIZE; i++) {
            ordered[i] = circular[(historyIndex + i) % HISTORY_SIZE];
        }
        return ordered;
    }

    private void notifySample(final BandwidthSample s) {
        final double[] dh = getOrderedHistory(downHistory);
        final double[] uh = getOrderedHistory(upHistory);
        for (Listener l : listeners) {
            l.onSample(s, dh, uh);
        }
    }

    private void notifyError(String msg) {
        for (Listener l : listeners) {
            l.onError(msg);
        }
    }
}
