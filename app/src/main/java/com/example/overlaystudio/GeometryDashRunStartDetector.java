package com.example.overlaystudio;

/**
 * Confirms a Geometry Dash run from a matching in-level progress HUD.
 * General screen motion is intentionally not accepted: menus and level-selection
 * transitions also animate. The HUD percentage must actually advance.
 */
public final class GeometryDashRunStartDetector {
    private static final int MAX_INITIAL_PERCENT = 15;
    private static final int MAX_CONFIRMATION_PERCENT = 20;
    private static final int MAX_START_STEP = 2;
    private static final long CONFIRMATION_WINDOW_MS = 1800L;

    private int candidatePercent = -1;
    private long candidateAtMs;
    private int startPercent = -1;
    private boolean started;

    public synchronized long observe(int percent, long timestampMs,
                                     boolean gameplayHudConfirmed) {
        if (started || percent < 0 || percent > 100 || timestampMs <= 0L) return 0L;
        if (!gameplayHudConfirmed || percent > MAX_CONFIRMATION_PERCENT) {
            clearCandidate();
            return 0L;
        }

        if (candidateAtMs <= 0L || timestampMs <= candidateAtMs
                || timestampMs - candidateAtMs > CONFIRMATION_WINDOW_MS) {
            setCandidateIfAtStart(percent, timestampMs);
            return 0L;
        }

        // A fixed preview percentage is not a gameplay start. The value must
        // increase while the separately detected HUD bar matches the OCR text.
        int delta = percent - candidatePercent;
        if (delta > 0 && delta <= MAX_START_STEP) {
            started = true;
            startPercent = candidatePercent;
            return timestampMs;
        }

        // Keep a stable candidate while the game is at 0%, but re-seed after
        // backwards reads or implausibly large jumps.
        if (delta < 0 || delta > MAX_START_STEP) {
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
