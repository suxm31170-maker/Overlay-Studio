package com.example.overlaystudio;

/**
 * Monotonic clock for the Geometry Dash rhythm lane.
 *
 * Screen capture cannot receive touch events from another app. It detects the
 * start of a run from sustained scene motion, so the small compensation offsets
 * the two-frame detection delay without relying on OCR progress updates.
 */
public final class GeometryDashPlaybackClock {
    public static final long PLAY_DETECTION_COMPENSATION_MS = 180L;

    private GeometryDashPlaybackClock() { }

    public static long startAt(long detectedAtMs) {
        if (detectedAtMs <= 0L) return 0L;
        return Math.max(1L, detectedAtMs - PLAY_DETECTION_COMPENSATION_MS);
    }

    public static long elapsedMs(long nowMs, long startAtMs) {
        if (nowMs <= 0L || startAtMs <= 0L || nowMs <= startAtMs) return 0L;
        return nowMs - startAtMs;
    }
}
