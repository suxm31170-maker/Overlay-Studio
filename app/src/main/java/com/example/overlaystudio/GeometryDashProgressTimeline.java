package com.example.overlaystudio;

/**
 * Progress-anchored clock for a Geometry Dash reference cue schedule.
 *
 * HUD percentages are coarse absolute measurements. They update the clock's
 * estimated speed and phase, but never snap the displayed position to a new
 * percentage. A bounded correction gradually removes phase error while the
 * cue lane keeps moving continuously.
 */
public final class GeometryDashProgressTimeline {
    public static final long PAUSE_AFTER_PROGRESS_MS = 1200L;

    private static final float MIN_PLAYBACK_RATE = 0.45f;
    private static final float MAX_PLAYBACK_RATE = 1.8f;
    private static final float RATE_SMOOTHING = 0.35f;
    private static final long PHASE_CORRECTION_WINDOW_MS = 1200L;
    private static final float MIN_PERCENT_ADVANCE = 0.05f;

    private final long durationMs;
    private float lastProgressPercent = -1f;
    private long anchorElapsedMs;
    private long anchorAtMs;
    private float playbackRate = 1f;
    private float correctionRate;
    private long correctionDurationMs;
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
        correctionRate = 0f;
        correctionDurationMs = 0L;
        hasRateSample = false;
        started = true;
        return true;
    }

    /**
     * Applies a newer forward progress observation without moving the displayed
     * cursor discontinuously. The position at sampleAtMs is preserved exactly;
     * only its future velocity is adjusted to converge on the new measurement.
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
        long displayedAtSample = getElapsedAt(sampleAtMs);
        if (displayedAtSample < 0L) return false;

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
        // A long gap is likely a pause or missing OCR. Do not interpret the
        // missing time as game speed; the absolute phase is caught up gradually.

        long targetElapsedMs = elapsedForPercent(nextPercent);
        long phaseErrorMs = targetElapsedMs - displayedAtSample;

        anchorElapsedMs = displayedAtSample;
        anchorAtMs = sampleAtMs;
        lastProgressPercent = nextPercent;

        if (phaseErrorMs == 0L) {
            correctionRate = 0f;
            correctionDurationMs = 0L;
        } else {
            float requestedCorrection = phaseErrorMs
                    / (float) PHASE_CORRECTION_WINDOW_MS;
            correctionRate = clamp(
                    requestedCorrection,
                    MIN_PLAYBACK_RATE - playbackRate,
                    MAX_PLAYBACK_RATE - playbackRate);
            if (Math.abs(correctionRate) < 0.0001f) {
                correctionRate = 0f;
                correctionDurationMs = 0L;
            } else {
                correctionDurationMs = Math.max(1L,
                        (long) Math.ceil(Math.abs(phaseErrorMs / correctionRate)));
            }
        }
        return true;
    }

    public synchronized long getElapsedAt(long nowMs) {
        if (!started) return -1L;
        return estimateElapsedAt(durationMs, anchorElapsedMs, anchorAtMs,
                playbackRate, correctionRate, correctionDurationMs, nowMs);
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

    /** Displayed cursor position at the most recent accepted progress sample. */
    public synchronized long getAnchorElapsedMs() {
        return anchorElapsedMs;
    }

    public synchronized long getAnchorAtMs() {
        return anchorAtMs;
    }

    /** Smoothed base rate estimated from recent progress changes. */
    public synchronized float getPlaybackRate() {
        return playbackRate;
    }

    /** Small bounded velocity adjustment used to remove phase error smoothly. */
    public synchronized float getCorrectionRate() {
        return correctionRate;
    }

    public synchronized long getCorrectionDurationMs() {
        return correctionDurationMs;
    }

    public synchronized void reset() {
        lastProgressPercent = -1f;
        anchorElapsedMs = 0L;
        anchorAtMs = 0L;
        playbackRate = 1f;
        correctionRate = 0f;
        correctionDurationMs = 0L;
        hasRateSample = false;
        started = false;
    }

    /**
     * Predicts between progress samples. The same linear correction is used by
     * the overlay process so cross-process preference reads remain continuous.
     */
    public static long estimateElapsedAt(long durationMs, long anchorElapsedMs,
                                         long anchorAtMs, float playbackRate,
                                         long nowMs) {
        return estimateElapsedAt(durationMs, anchorElapsedMs, anchorAtMs,
                playbackRate, 0f, 0L, nowMs);
    }

    public static long estimateElapsedAt(long durationMs, long anchorElapsedMs,
                                         long anchorAtMs, float playbackRate,
                                         float correctionRate, long correctionDurationMs,
                                         long nowMs) {
        if (durationMs <= 0L || anchorElapsedMs < 0L || anchorAtMs <= 0L
                || nowMs < anchorAtMs || !Float.isFinite(playbackRate)
                || playbackRate <= 0f || !Float.isFinite(correctionRate)
                || correctionDurationMs < 0L) {
            return -1L;
        }

        long age = Math.min(PAUSE_AFTER_PROGRESS_MS, nowMs - anchorAtMs);
        long correctionAge = Math.min(age, correctionDurationMs);
        double estimated = anchorElapsedMs
                + age * (double) playbackRate
                + correctionAge * (double) correctionRate;
        long rounded = Math.round(estimated);
        return Math.min(durationMs, Math.max(0L, rounded));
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
