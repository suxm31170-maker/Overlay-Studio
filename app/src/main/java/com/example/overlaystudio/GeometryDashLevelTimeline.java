package com.example.overlaystudio;

/** Converts official level-map X coordinates into a fixed level timeline. */
public final class GeometryDashLevelTimeline {
    private GeometryDashLevelTimeline() { }

    /**
     * Maps a world coordinate to its expected elapsed time using the level's
     * measured start/end coordinates and known full-run duration.
     */
    public static long worldXToTimeMs(float worldX, float levelStartX,
                                      float levelEndX, long durationMs) {
        if (!Float.isFinite(worldX) || !Float.isFinite(levelStartX)
                || !Float.isFinite(levelEndX) || levelEndX <= levelStartX
                || durationMs <= 0L) {
            return -1L;
        }

        float progress = (worldX - levelStartX) / (levelEndX - levelStartX);
        progress = Math.max(0f, Math.min(1f, progress));
        return Math.round(progress * durationMs);
    }

    /** Converts a map position into the cue time, applying a pre-hazard lead. */
    public static long cueTimeBeforeHazardMs(float hazardWorldX,
                                              float levelStartX,
                                              float levelEndX,
                                              long durationMs,
                                              long leadMs) {
        long hazardTime = worldXToTimeMs(
                hazardWorldX, levelStartX, levelEndX, durationMs);
        if (hazardTime < 0L) return -1L;
        return Math.max(0L, hazardTime - Math.max(0L, leadMs));
    }
}
