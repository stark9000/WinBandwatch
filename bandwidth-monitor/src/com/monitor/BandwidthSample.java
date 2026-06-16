package com.monitor;

/**
 * One point-in-time snapshot of adapter traffic,
 * plus the calculated speed derived from two consecutive snapshots.
 */
public class BandwidthSample {

    // Raw cumulative counters from OS (bytes since boot)
    public final long bytesIn;
    public final long bytesOut;
    public final long timestampMs;

    // Calculated speeds (Mbps) — filled in after diffing with previous sample
    public double mbpsDown = 0.0;
    public double mbpsUp   = 0.0;

    // Session totals (bytes transferred since monitoring started)
    public long sessionBytesIn  = 0;
    public long sessionBytesOut = 0;

    public BandwidthSample(long bytesIn, long bytesOut, long timestampMs) {
        this.bytesIn     = bytesIn;
        this.bytesOut    = bytesOut;
        this.timestampMs = timestampMs;
    }

    /**
     * Calculates speed between this sample and a previous one.
     *
     * @param previous  the last sample taken
     */
    public void calculateSpeed(BandwidthSample previous) {
        double elapsedSec = (this.timestampMs - previous.timestampMs) / 1000.0;
        if (elapsedSec <= 0) return;

        long deltaIn  = this.bytesIn  - previous.bytesIn;
        long deltaOut = this.bytesOut - previous.bytesOut;

        // Guard against counter resets or wraparound
        if (deltaIn  < 0) deltaIn  = 0;
        if (deltaOut < 0) deltaOut = 0;

        // bytes → bits → Megabits per second
        this.mbpsDown = (deltaIn  * 8.0) / 1_000_000.0 / elapsedSec;
        this.mbpsUp   = (deltaOut * 8.0) / 1_000_000.0 / elapsedSec;
    }

    /** Formats bytes into a human-readable string (B / KB / MB / GB). */
    public static String formatBytes(long bytes) {
        if (bytes < 1024)
            return bytes + " B";
        else if (bytes < 1024 * 1024)
            return String.format("%.1f KB", bytes / 1024.0);
        else if (bytes < 1024L * 1024 * 1024)
            return String.format("%.2f MB", bytes / (1024.0 * 1024));
        else
            return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    /** Formats Mbps nicely. */
    public static String formatMbps(double mbps) {
        if (mbps < 0.01) return "0.00 Mbps";
        return String.format("%.2f Mbps", mbps);
    }
}
