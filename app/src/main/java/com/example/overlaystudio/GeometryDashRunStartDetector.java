package com.example.overlaystudio;

/**
 * Confirms the beginning of a real Geometry Dash run.
 *
 * A low percentage alone can be read from a menu, preview, or transition.
 * The detector therefore requires the HUD percentage to advance AND recent
 * horizontal scene movement before it releases the start timestamp.
 */
public final class GeometryDashRunStartDetector {
    private static final int MAX_INITIAL_PERCENT = 5;
    private static final int MAX_CONFIRMATION_PERCENT = 15;
    private static final long CONFIRMATION_WINDOW_MS = 2000L;

    private int candidatePercent = -1;
    private long candidateAtMs;
    private int startPercent = -1;
    private boolean started;

    /**
     * Returns the timestamp of the first low-percent reading once both
     * forward HUD progress and recent scene movement are confirmed.
     */
    public synchronized long observe(int percent, long timestampMs,
                                     boolean sceneAdvancing) {
        if (started || percent < 0 || percent > 100 || timestampMs <= 0L) {
            return 0L;
        }

        if (candidateAtMs <= 0L || timestampMs <= candidateAtMs
                || timestampMs - candidateAtMs > CONFIRMATION_WINDOW_MS) {
            setCandidateIfAtStart(percent, timestampMs);
            return 0L;
        }

        if (percent > MAX_CONFIRMATION_PERCENT) {
            clearCandidate();
            return 0L;
        }

        if (percent > candidatePercent && sceneAdvancing) {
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
        clearCandidate();
        startPercent = -1;
        started = false;
    }

    private void setCandidateIfAtStart(int percent, long timestampMs) {
        if (percent <= MAX_INITIAL_PERCENT) {
            candidatePercent = percent;
            candidateAtMs = timestampMs;
        } else {
            clearCandidate();
        }
    }

    private void clearCandidate() {
        candidatePercent = -1;
        candidateAtMs = 0L;
    }
}
