package com.example.overlaystudio;

/**
 * Smooth progress interpolation for fallback schedules whose coordinates are
 * normalized to 0..1000. These values must never use the physical game-world
 * speed constants used by imported obstacle maps.
 */
public final class GeometryDashProgressMotion {
    public static final float DEFAULT_NORMALIZED_UNITS_PER_SECOND = 10f;

    private static final float MIN_SPEED = 1.5f;
    private static final float MAX_SPEED = 120f;
    private static final long MAX_INTERPOLATION_MS = 2500L;

    private GeometryDashProgressMotion() { }

    public static float estimateSpeed(float previousX, float currentX,
                                       long elapsedMs, float previousEstimate) {
        if (!Float.isFinite(previousX) || !Float.isFinite(currentX)
                || elapsedMs < 200L || elapsedMs > 5000L
                || currentX <= previousX) {
            return clampSpeed(previousEstimate);
        }

        float measured = (currentX - previousX) * 1000f / elapsedMs;
        if (!Float.isFinite(measured) || measured < MIN_SPEED || measured > MAX_SPEED) {
            return clampSpeed(previousEstimate);
        }

        float baseline = clampSpeed(previousEstimate);
        // Integer HUD percentages are quantized in 1% steps; blend several
        // observations instead of letting one interval dictate the lane speed.
        return baseline * 0.75f + measured * 0.25f;
    }

    public static float advanceProgress(float anchorX, float speedUnitsPerSecond,
                                        long elapsedMs, float latestObservedX,
                                        float levelEndX) {
        if (!Float.isFinite(anchorX) || !Float.isFinite(speedUnitsPerSecond)
                || !Float.isFinite(latestObservedX) || !Float.isFinite(levelEndX)
                || speedUnitsPerSecond <= 0f || elapsedMs < 0L) {
            return Float.NaN;
        }

        long boundedElapsed = Math.min(elapsedMs, MAX_INTERPOLATION_MS);
        float predicted = anchorX
                + clampSpeed(speedUnitsPerSecond) * boundedElapsed / 1000f;
        // Never predict beyond the latest accepted HUD position. This prevents
        // an estimated speed from sending dots ahead of the actual level progress.
        float target = Math.max(anchorX, Math.min(levelEndX, latestObservedX));
        return Math.max(anchorX, Math.min(predicted, target));
    }

    public static float smoothPositionAnchor(float predictedX, float measuredX) {
        if (!Float.isFinite(predictedX) || !Float.isFinite(measuredX)) {
            return Float.NaN;
        }
        float correction = (measuredX - predictedX) * 0.35f;
        correction = Math.max(-5f, Math.min(5f, correction));
        return predictedX + correction;
    }

    private static float clampSpeed(float value) {
        if (!Float.isFinite(value)) return DEFAULT_NORMALIZED_UNITS_PER_SECOND;
        return Math.max(MIN_SPEED, Math.min(MAX_SPEED, value));
    }
}
