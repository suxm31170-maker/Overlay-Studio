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

    /**
     * Converts a press-to-release world interval into its visible horizontal width.
     * The interval is drawn as a dash: its left edge is the press cue and its
     * right edge is the release cue.
     */
    public static float cueScreenWidth(float startX, float endX, float viewWidth,
                                       float hitLineRatio, float worldUnitsPerWidth) {
        if (!Float.isFinite(startX) || !Float.isFinite(endX) || endX <= startX
                || !Float.isFinite(viewWidth) || viewWidth <= 0f
                || !Float.isFinite(hitLineRatio)
                || !Float.isFinite(worldUnitsPerWidth) || worldUnitsPerWidth <= 0f) {
            return Float.NaN;
        }
        float safeRatio = Math.max(0f, Math.min(0.95f, hitLineRatio));
        float usableWidth = viewWidth * (1f - safeRatio);
        return (endX - startX) * usableWidth / worldUnitsPerWidth;
    }

    /**
     * Maps Geometry Dash's visible completion percentage to the imported level X range.
     * The result is approximate until the HUD percentage detector is calibrated on-device.
     */
    public static float progressXFromPercent(float percent, float levelStartX, float levelEndX) {
        if (!Float.isFinite(percent) || !Float.isFinite(levelStartX)
                || !Float.isFinite(levelEndX) || levelEndX <= levelStartX) {
            return Float.NaN;
        }
        float safePercent = Math.max(0f, Math.min(100f, percent));
        return levelStartX + (levelEndX - levelStartX) * (safePercent / 100f);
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
