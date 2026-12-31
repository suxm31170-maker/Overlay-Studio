package com.example.overlaystudio;

/**
 * Confirms a Geometry Dash run from a matching in-level progress HUD, or from
 * low HUD percentage readings corroborated by sustained lower-scene scrolling.
 *
 * Scene motion alone is never enough: level-selection and menu transitions
 * can animate too, so the HUD percentage remains a required second signal.
 */
public final class GeometryDashRunStartDetector {
    private static final int MAX_INITIAL_PERCENT = 15;
    private static final int MAX_CONFIRMATION_PERCENT = 20;
    private static final int MAX_MATCH_DIFFERENCE = 2;
    private static final int REQUIRED_HUD_SAMPLES = 2;
    private static final long CONFIRMATION_WINDOW_MS = 1500L;
    private static final int REQUIRED_SCENE_MOTION_SAMPLES = 4;
    private static final long MAX_SCENE_MOTION_GAP_MS = 250L;
    private static final long MAX_SCENE_MOTION_AGE_MS = 650L;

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
     * Returns a timestamp only after two recent low OCR readings are
     * corroborated by either the in-level progress bar or recent scene motion.
     */
    public synchronized long observe(int percent, long timestampMs,
                                     boolean gameplayHudConfirmed) {
        if (started || percent < 0 || percent > 100 || timestampMs <= 0L) {
            return 0L;
        }

        // A percentage by itself is not enough to distinguish gameplay from menus.
        if (!gameplayHudConfirmed && !hasRecentSceneMotion(timestampMs)) {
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

        // A larger OCR jump becomes a fresh candidate and still needs another
        // independently corroborated reading.
        setCandidateIfAtStart(percent, timestampMs);
        return 0L;
    }

    /**
     * Tracks consecutive camera shifts in the same direction. This is only
     * supporting evidence; it cannot start a run without a low HUD percentage.
     */
    public synchronized void observeSceneMotion(int shiftPixels, long timestampMs) {
        if (started) return;
        if (timestampMs <= 0L) {
            clearSceneMotionCandidate();
            return;
        }
        if (shiftPixels == 0) {
            if (sceneMotionLastAtMs <= 0L
                    || timestampMs - sceneMotionLastAtMs > MAX_SCENE_MOTION_GAP_MS) {
                clearSceneMotionCandidate();
            }
            return;
        }

        int direction = Integer.compare(shiftPixels, 0);
        if (sceneMotionSamples == 0 || timestampMs <= sceneMotionLastAtMs
                || timestampMs - sceneMotionLastAtMs > MAX_SCENE_MOTION_GAP_MS
                || direction != sceneMotionDirection) {
            sceneMotionDirection = direction;
            sceneMotionSamples = 1;
            sceneMotionCandidateAtMs = timestampMs;
            sceneMotionLastAtMs = timestampMs;
            return;
        }

        sceneMotionLastAtMs = timestampMs;
        sceneMotionSamples = Math.min(REQUIRED_SCENE_MOTION_SAMPLES,
                sceneMotionSamples + 1);
    }

    public synchronized boolean hasRecentSceneMotion(long timestampMs) {
        return !started && timestampMs > 0L
                && sceneMotionSamples >= REQUIRED_SCENE_MOTION_SAMPLES
                && sceneMotionCandidateAtMs > 0L
                && timestampMs >= sceneMotionCandidateAtMs
                && sceneMotionLastAtMs > 0L
                && Math.abs(timestampMs - sceneMotionLastAtMs)
                <= MAX_SCENE_MOTION_AGE_MS;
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
