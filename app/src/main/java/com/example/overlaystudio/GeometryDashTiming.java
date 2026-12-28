package com.example.overlaystudio;

/**
 * Timing calculations for the built-in Geometry Dash level guide.
 *
 * Level object coordinates are in game units. Progress gives the current X
 * coordinate, while progress deltas provide a live speed estimate that
 * naturally follows speed portals.
 */
public final class GeometryDashTiming {
    private GeometryDashTiming() { }

    // 1x is about 10.386 grid blocks/second; one block is 30 game units.
    public static final float DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND = 311.58f;

    // Initial cube timing lead. This is a calibration value, not a universal
    // guarantee; collision spacing and game mode can require later tuning.
    public static final float INITIAL_JUMP_LEAD_SECONDS = 0.18f;

    public static float jumpCueWorldX(float spikeWorldX, float speedUnitsPerSecond) {
        if (!Float.isFinite(spikeWorldX) || !Float.isFinite(speedUnitsPerSecond)
                || speedUnitsPerSecond <= 0f) {
            return Float.NaN;
        }
        float speed = clamp(speedUnitsPerSecond, 80f, 1200f);
        return spikeWorldX - speed * INITIAL_JUMP_LEAD_SECONDS;
    }

    /**
     * Estimates speed from two increasing level-position samples.
     * Returns the previous estimate for stale, noisy, or implausible samples.
     */
    public static float estimateSpeed(float previousX, float currentX,
                                      long elapsedMs, float previousEstimate) {
        if (!Float.isFinite(previousX) || !Float.isFinite(currentX)
                || elapsedMs < 150L || elapsedMs > 5000L
                || currentX <= previousX) {
            return validSpeed(previousEstimate)
                    ? clamp(previousEstimate, 80f, 1200f)
                    : DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND;
        }

        float measured = (currentX - previousX) * 1000f / elapsedMs;
        if (!Float.isFinite(measured) || measured < 80f || measured > 1200f) {
            return validSpeed(previousEstimate)
                    ? clamp(previousEstimate, 80f, 1200f)
                    : DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND;
        }

        float baseline = validSpeed(previousEstimate)
                ? clamp(previousEstimate, 80f, 1200f)
                : measured;
        // Smooth percentage OCR quantisation while adapting to speed portals.
        return baseline * 0.65f + measured * 0.35f;
    }

    private static boolean validSpeed(float value) {
        return Float.isFinite(value) && value > 0f;
    }

    private static float clamp(float value, float minimum, float maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
