package com.example.overlaystudio;

/**
 * Confirms a Geometry Dash run from either the matching in-level progress HUD
 * or sustained, same-direction camera scrolling in the lower gameplay scene.
 *
 * The scene-motion fallback exists because HUD-fill detection and OCR are
 * visual estimates and may not agree on every device or display scale.
 */
public final class GeometryDashRunStartDetector {
    private static final int MAX_INITIAL_PERCENT = 15;
    private static final int MAX_CONFIRMATION_PERCENT = 20;
    private static final int MAX_MATCH_DIFFERENCE = 2;
    private static final int REQUIRED_HUD_SAMPLES = 2;
    private static final long CONFIRMATION_WINDOW_MS = 1500L;
    private static final int REQUIRED_SCENE_MOTION_SAMPLES = 4;
    private static final long MAX_SCENE_MOTION_GAP_MS = 250L;

    private int candidatePercent = -1;
    private long candidateAtMs;
    private int matchingHudSamples;
    private int startPercent = -1;
    private boolean started;

    private int sceneMotionDirection;
    private int sceneMotionSamples;
    private long sceneMotionCandidateAtMs;
    private long sceneMotionLastAtMs;

    /**
     * Returns a timestamp only after two recent OCR readings agree with the
     * separately detected top HUD progress bar.
     */
    public synchronized long observe(int percent, long timestampMs,
                                     boolean gameplayHudConfirmed) {
        if (started || percent < 0 || percent > 100 || timestampMs <= 0L) {
            return 0L;
        }

        // Never seed or confirm a run from menu text alone.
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
                clearSceneMotionCandidate();
                return timestampMs;
            }
            return 0L;
        }

        // A larger OCR jump is not accepted as proof; it becomes a fresh
        // candidate and still needs another independently matching HUD sample.
        setCandidateIfAtStart(percent, timestampMs);
        return 0L;
    }

    /**
     * Fallback for devices where the HUD progress bar cannot be read reliably.
     * Four recent same-direction camera shifts are required; a paused/static
     * frame, direction reversal, or long gap breaks the candidate sequence.
     *
     * @return the first observed scene-motion timestamp when a run is confirmed
     */
    public synchronized long observeSceneMotion(int shiftPixels, long timestampMs) {
        if (started) return 0L;
        if (timestampMs <= 0L) {
            clearSceneMotionCandidate();
            return 0L;
        }
        if (shiftPixels == 0) {
            if (sceneMotionLastAtMs <= 0L
                    || timestampMs - sceneMotionLastAtMs > MAX_SCENE_MOTION_GAP_MS) {
                clearSceneMotionCandidate();
            }
            return 0L;
        }

        int direction = Integer.compare(shiftPixels, 0);
        if (sceneMotionSamples == 0 || timestampMs <= sceneMotionLastAtMs
                || timestampMs - sceneMotionLastAtMs > MAX_SCENE_MOTION_GAP_MS
                || direction != sceneMotionDirection) {
            sceneMotionDirection = direction;
            sceneMotionSamples = 1;
            sceneMotionCandidateAtMs = timestampMs;
            sceneMotionLastAtMs = timestampMs;
            return 0L;
        }

        sceneMotionLastAtMs = timestampMs;
        sceneMotionSamples++;
        if (sceneMotionSamples < REQUIRED_SCENE_MOTION_SAMPLES) return 0L;

        started = true;
        startPercent = 0;
        long detectedRunAtMs = sceneMotionCandidateAtMs;
        clearCandidate();
        clearSceneMotionCandidate();
        return detectedRunAtMs;
    }

    public synchronized boolean hasStarted() {
        return started;
    }

    public synchronized int getStartPercent() {
        return startPercent;
    }

    public synchronized void reset() {
        clearCandidate();
        clearSceneMotionCandidate();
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

    private void clearSceneMotionCandidate() {
        sceneMotionDirection = 0;
        sceneMotionSamples = 0;
        sceneMotionCandidateAtMs = 0L;
        sceneMotionLastAtMs = 0L;
    }
}
