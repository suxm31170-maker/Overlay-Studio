package com.example.overlaystudio;

/**
 * Confirms a Geometry Dash run from a matching in-level progress HUD, low HUD
 * percentages corroborated by scene motion, or sustained same-direction camera
 * scrolling. The scene-only fallback is deliberately slower than HUD detection
 * so a short menu animation cannot start the cue timeline.
 */
public final class GeometryDashRunStartDetector {
    private static final int MAX_INITIAL_PERCENT = 15;
    private static final int MAX_CONFIRMATION_PERCENT = 20;
    private static final int MAX_MATCH_DIFFERENCE = 2;
    private static final int REQUIRED_HUD_SAMPLES = 2;
    private static final long CONFIRMATION_WINDOW_MS = 1500L;
    private static final int REQUIRED_SCENE_MOTION_SAMPLES = 4;
    private static final int REQUIRED_SCENE_START_SAMPLES = 9;
    private static final long MAX_SCENE_MOTION_GAP_MS = 250L;
    private static final long MAX_SCENE_MOTION_AGE_MS = 650L;
    private static final long MIN_SCENE_START_DURATION_MS = 700L;
    private static final int MIN_SCENE_START_SHIFT_PIXELS = 8;

    private int candidatePercent = -1;
    private long candidateAtMs;
    private int matchingHudSamples;
    private int startPercent = -1;
    private boolean started;

    private int sceneMotionDirection;
    private int sceneMotionSamples;
    private int sceneMotionDistancePixels;
    private long sceneMotionCandidateAtMs;
    private long sceneMotionLastAtMs;

    /**
     * Returns a timestamp after two recent low OCR readings are corroborated
     * by either the in-level progress bar or recent lower-scene movement.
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
     * Tracks same-direction camera shifts. Four samples can corroborate OCR;
     * nine samples spanning at least 700 ms and eight pixels can independently
     * start the run if percentage OCR fails entirely.
     *
     * @return the first motion timestamp once sustained scrolling confirms a run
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
            sceneMotionDistancePixels = Math.abs(shiftPixels);
            sceneMotionCandidateAtMs = timestampMs;
            sceneMotionLastAtMs = timestampMs;
            return 0L;
        }

        sceneMotionLastAtMs = timestampMs;
        sceneMotionSamples++;
        sceneMotionDistancePixels += Math.abs(shiftPixels);

        long motionDuration = sceneMotionLastAtMs - sceneMotionCandidateAtMs;
        if (sceneMotionSamples >= REQUIRED_SCENE_START_SAMPLES
                && motionDuration >= MIN_SCENE_START_DURATION_MS
                && sceneMotionDistancePixels >= MIN_SCENE_START_SHIFT_PIXELS) {
            started = true;
            startPercent = 0;
            long detectedRunAtMs = sceneMotionCandidateAtMs;
            clearCandidate();
            clearSceneMotionCandidate();
            return detectedRunAtMs;
        }
        return 0L;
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
        sceneMotionDistancePixels = 0;
        sceneMotionCandidateAtMs = 0L;
        sceneMotionLastAtMs = 0L;
    }
}
