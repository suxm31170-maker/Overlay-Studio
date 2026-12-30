package com.example.overlaystudio;

/**
 * Confirms a Geometry Dash run from the in-level percentage HUD.
 *
 * A single HUD number is not enough: menus and transitions can animate too.
 * The detector waits for a low starting percentage followed by forward
 * progress, then returns the timestamp of that first low reading.
 */
public final class GeometryDashRunStartDetector {
    private static final int MAX_INITIAL_PERCENT = 5;
    private static final int MAX_CONFIRMATION_PERCENT = 10;
    private static final long CONFIRMATION_WINDOW_MS = 6000L;

    private int candidatePercent = -1;
    private long candidateAtMs;
    private int startPercent = -1;
    private boolean started;

    /**
     * Returns the estimated run-start timestamp once confirmed, otherwise 0.
     * The first reading must be near the beginning of the level, and a later
     * reading must show plausible forward progress within the confirmation window.
     */
    public synchronized long observe(int percent, long timestampMs) {
        if (started || percent < 0 || percent > 100 || timestampMs <= 0L) {
            return 0L;
        }

        if (candidateAtMs <= 0L || timestampMs <= candidateAtMs
                || timestampMs - candidateAtMs > CONFIRMATION_WINDOW_MS) {
            setCandidateIfAtStart(percent, timestampMs);
            return 0L;
        }

        if (percent > candidatePercent && percent <= MAX_CONFIRMATION_PERCENT) {
            started = true;
            startPercent = candidatePercent;
            return candidateAtMs;
        }

        if (percent <= MAX_INITIAL_PERCENT && percent < candidatePercent) {
            setCandidateIfAtStart(percent, timestampMs);
        }
        return 0L;
    }

    public synchronized boolean hasStarted() {
        return started;
    }

    public synchronized int getStartPercent() {
        return startPercent;
    }

    public synchronized void reset() {
        candidatePercent = -1;
        candidateAtMs = 0L;
        startPercent = -1;
        started = false;
    }

    private void setCandidateIfAtStart(int percent, long timestampMs) {
        if (percent <= MAX_INITIAL_PERCENT) {
            candidatePercent = percent;
            candidateAtMs = timestampMs;
        } else {
            candidatePercent = -1;
            candidateAtMs = 0L;
        }
    }
}
