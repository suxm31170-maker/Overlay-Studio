package com.example.overlaystudio;

/**
 * Coordinate mapping for the Geometry Dash rhythm lane.
 *
 * The track is position-based, not time-based: official level X coordinates are
 * mapped relative to the current level position. Live position calibration is
 * a separate step and must not be replaced with invented timestamps.
 */
public final class GeometryDashRhythmTrack {
    private GeometryDashRhythmTrack() { }

    public static float cueScreenX(float cueX, float progressX, float viewWidth,
                                   float hitLineRatio, float worldUnitsPerWidth) {
        if (!Float.isFinite(cueX) || !Float.isFinite(progressX)
                || !Float.isFinite(viewWidth) || viewWidth <= 0f
                || !Float.isFinite(hitLineRatio)
                || !Float.isFinite(worldUnitsPerWidth) || worldUnitsPerWidth <= 0f) {
            return Float.NaN;
        }
        float safeRatio = Math.max(0f, Math.min(0.95f, hitLineRatio));
        float hitLineX = viewWidth * safeRatio;
        float usableWidth = Math.max(1f, viewWidth - hitLineX);
        float pixelsPerWorldUnit = usableWidth / worldUnitsPerWidth;
        return hitLineX + (cueX - progressX) * pixelsPerWorldUnit;
    }

    public static float progressAt(int seekProgress, int seekMaximum,
                                   float minimumX, float maximumX) {
        if (!Float.isFinite(minimumX) || !Float.isFinite(maximumX)) return 0f;
        if (seekMaximum <= 0 || maximumX <= minimumX) return minimumX;
        int clamped = Math.max(0, Math.min(seekMaximum, seekProgress));
        float fraction = clamped / (float) seekMaximum;
        return minimumX + (maximumX - minimumX) * fraction;
    }
}
