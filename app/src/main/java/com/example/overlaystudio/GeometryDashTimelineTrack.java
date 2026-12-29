package com.example.overlaystudio;

/** Constant-speed time-to-pixel mapping for the Geometry Dash rhythm lane. */
public final class GeometryDashTimelineTrack {
    private GeometryDashTimelineTrack() { }

    public static float cueScreenX(long cueTimeMs, long elapsedMs,
                                   float hitLineX, float usableWidth,
                                   long lookaheadMs) {
        if (cueTimeMs < 0L || elapsedMs < 0L
                || !Float.isFinite(hitLineX) || !Float.isFinite(usableWidth)
                || usableWidth <= 0f || lookaheadMs <= 0L) {
            return Float.NaN;
        }
        return hitLineX + (cueTimeMs - elapsedMs) * usableWidth / (float) lookaheadMs;
    }

    public static float cueScreenWidth(long startMs, long endMs,
                                       float usableWidth, long lookaheadMs) {
        if (startMs < 0L || endMs <= startMs
                || !Float.isFinite(usableWidth) || usableWidth <= 0f
                || lookaheadMs <= 0L) {
            return Float.NaN;
        }
        return (endMs - startMs) * usableWidth / (float) lookaheadMs;
    }
}
