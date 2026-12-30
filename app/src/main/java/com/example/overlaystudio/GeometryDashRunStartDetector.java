package com.example.overlaystudio;

/**
 * Confirms a Geometry Dash run from a matching in-level progress HUD.
 * General screen motion is intentionally not accepted: menus and level-selection
 * transitions also animate.
 */
public final class GeometryDashRunStartDetector {
    private static final int MAX_INITIAL_PERCENT = 15;
    private static final int MAX_CONFIRMATION_PERCENT = 20;
    private static final int MAX_MATCH_DIFFERENCE = 2;
    private static final int REQUIRED_HUD_SAMPLES = 2;
    private static final long CONFIRMATION_WINDOW_MS = 1500L;

    private int candidatePercent = -1;
    private long candidateAtMs;
    private int matchingHudSamples;
    private int startPercent = -1;
    private boolean started;

    /**
     * Returns a timestamp only after two recent OCR readings agree with the
     * separately detected top HUD progress bar.
     */
    public synchronized long observe(int percent, long timestampMs,
                                     boolean gameplayHudConfirmed) {
        if (started || percent < 0 || percent > 100 || timestampMs <= 0L) {
            return 0L;
        }

        // Never seed or confirm a run from menu text or general scene movement.
        if (!gameplayHudConfirmed) {
            clearCandidate();
            return 0L;
        }

        if (percent > MAX_CONFIRMATION_PERCENT) {
            clearCandidate();
            return 0L;
        }

        if (candidateAtMs <= 0L || timestampMs <= candidateAtMs
                || timestampMs - candidateAtMs > CONFIRMATION_WINDOW_MS) {
            setCandidateIfAtStart(percent, timestampMs);
            return 0L;
        }

        if (Math.abs(percent - candidatePercent) <= MAX_MATCH_DIFFERENCE
                && percent <= MAX_INITIAL_PERCENT) {
            matchingHudSamples++;
            candidatePercent = percent;
            if (matchingHudSamples >= REQUIRED_HUD_SAMPLES) {
                started = true;
                startPercent = candidatePercent;
                return timestampMs;
            }
            return 0L;
        }

        // A larger OCR jump is not accepted as proof; it becomes a fresh
        // candidate and still needs another independently matching HUD sample.
        setCandidateIfAtStart(percent, timestampMs);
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
            matchingHudSamples = 1;
        } else {
            clearCandidate();
        }
    }

    private void clearCandidate() {
        candidatePercent = -1;
        candidateAtMs = 0L;
        matchingHudSamples = 0;
    }
}
