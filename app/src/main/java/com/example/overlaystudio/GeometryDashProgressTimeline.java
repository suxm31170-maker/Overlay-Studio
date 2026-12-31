package com.example.overlaystudio;

/**
 * Progress-anchored clock for a Geometry Dash reference cue schedule.
 *
 * Observed HUD percentages are absolute timeline anchors. Between readings,
 * the cue clock interpolates using a bounded rate estimated from recent
 * progress changes. It stops extrapolating after a short no-progress window,
 * so pausing the game does not leave the rhythm lane running away.
 */
public final class GeometryDashProgressTimeline {
    public static final long PAUSE_AFTER_PROGRESS_MS = 1200L;
    private static final float MIN_PLAYBACK_RATE = 0.45f;
    private static final float MAX_PLAYBACK_RATE = 1.8f;
    private static final float RATE_SMOOTHING = 0.35f;
    private static final float MIN_PERCENT_ADVANCE = 0.05f;

    private final long durationMs;
    private float lastProgressPercent = -1f;
    private long anchorElapsedMs;
    private long anchorAtMs;
    private float playbackRate = 1f;
    private boolean hasRateSample;
    private boolean started;

    public GeometryDashProgressTimeline(long durationMs) {
        if (durationMs <= 0L) {
            throw new IllegalArgumentException("Timeline duration must be positive.");
        }
        this.durationMs = durationMs;
    }

    /** Starts or resets the schedule at an observed absolute HUD percentage. */
    public synchronized boolean start(float progressPercent, long sampleAtMs) {
        if (!isValidProgress(progressPercent) || sampleAtMs <= 0L) return false;
        lastProgressPercent = clamp(progressPercent, 0f, 100f);
        anchorElapsedMs = elapsedForPercent(lastProgressPercent);
        anchorAtMs = sampleAtMs;
        playbackRate = 1f;
        hasRateSample = false;
        started = true;
        return true;
    }

    /**
     * Applies a newer forward progress observation. Backward movement must be
     * confirmed as a retry by the caller and applied through start().
     */
    public synchronized boolean observe(float progressPercent, long sampleAtMs) {
        if (!started || !isValidProgress(progressPercent)
                || sampleAtMs <= anchorAtMs) {
            return false;
        }

        float nextPercent = clamp(progressPercent, 0f, 100f);
        float deltaPercent = nextPercent - lastProgressPercent;
        if (deltaPercent <= MIN_PERCENT_ADVANCE) return false;

        long elapsedSinceLastProgress = sampleAtMs - anchorAtMs;
        if (elapsedSinceLastProgress <= PAUSE_AFTER_PROGRESS_MS) {
            float expectedTimelineDelta = durationMs * deltaPercent / 100f;
            float measuredRate = expectedTimelineDelta / elapsedSinceLastProgress;
            measuredRate = clamp(measuredRate, MIN_PLAYBACK_RATE, MAX_PLAYBACK_RATE);
            if (!hasRateSample) {
                playbackRate = measuredRate;
                hasRateSample = true;
            } else {
                playbackRate = clamp(
                        playbackRate * (1f - RATE_SMOOTHING)
                                + measuredRate * RATE_SMOOTHING,
                        MIN_PLAYBACK_RATE, MAX_PLAYBACK_RATE);
            }
        }
        // A long interval means the game was likely paused or OCR was absent.
        // Keep the previous rate rather than interpreting pause time as speed.

        lastProgressPercent = nextPercent;
        anchorElapsedMs = elapsedForPercent(nextPercent);
        anchorAtMs = sampleAtMs;
        return true;
    }

    public synchronized long getElapsedAt(long nowMs) {
        if (!started) return -1L;
        return estimateElapsedAt(
                durationMs, anchorElapsedMs, anchorAtMs, playbackRate, nowMs);
    }

    public synchronized boolean isPausedAt(long nowMs) {
        return started && isPausedAt(anchorAtMs, lastProgressPercent, nowMs);
    }

    public synchronized boolean isStarted() {
        return started;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public synchronized float getLastProgressPercent() {
        return lastProgressPercent;
    }

    public synchronized long getAnchorElapsedMs() {
        return anchorElapsedMs;
    }

    public synchronized long getAnchorAtMs() {
        return anchorAtMs;
    }

    public synchronized float getPlaybackRate() {
        return playbackRate;
    }

    public synchronized void reset() {
        lastProgressPercent = -1f;
        anchorElapsedMs = 0L;
        anchorAtMs = 0L;
        playbackRate = 1f;
        hasRateSample = false;
        started = false;
    }

    /**
     * Estimates display time using only the latest accepted progress anchor.
     * Extrapolation is capped; stale progress cannot advance cues indefinitely.
     */
    public static long estimateElapsedAt(long durationMs, long anchorElapsedMs,
                                         long anchorAtMs, float playbackRate,
                                         long nowMs) {
        if (durationMs <= 0L || anchorElapsedMs < 0L || anchorAtMs <= 0L
                || nowMs < anchorAtMs || !Float.isFinite(playbackRate)
                || playbackRate <= 0f) {
            return -1L;
        }
        long age = Math.min(PAUSE_AFTER_PROGRESS_MS, nowMs - anchorAtMs);
        long extrapolated = anchorElapsedMs + Math.round(age * playbackRate);
        return Math.min(durationMs, Math.max(0L, extrapolated));
    }

    public static boolean isPausedAt(long anchorAtMs, float progressPercent,
                                     long nowMs) {
        if (anchorAtMs <= 0L || nowMs < anchorAtMs
                || !isValidProgress(progressPercent) || progressPercent >= 100f) {
            return false;
        }
        return nowMs - anchorAtMs >= PAUSE_AFTER_PROGRESS_MS;
    }

    private long elapsedForPercent(float percent) {
        return GeometryDashInputPlan.elapsedAtProgressPercent(durationMs, percent);
    }

    private static boolean isValidProgress(float percent) {
        return Float.isFinite(percent) && percent >= 0f && percent <= 100f;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
