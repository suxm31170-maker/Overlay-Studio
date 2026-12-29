package com.example.overlaystudio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Converts official Geometry Dash level-map X coordinates into elapsed time.
 *
 * Unlike a simple percentage-to-time line, this integrates the actual speed
 * portals contained in each official map. A known Stereo Madness run is used
 * only to calibrate the shared map-unit scale.
 */
public final class GeometryDashLevelTimeline {
    public static final float NORMAL_SPEED_UNITS_PER_SECOND = 311.58f;
    public static final float SLOW_SPEED_UNITS_PER_SECOND = 251.16f;
    public static final float FAST_SPEED_UNITS_PER_SECOND = 387.42f;
    public static final float VERY_FAST_SPEED_UNITS_PER_SECOND = 468.00f;

    private final float levelStartX;
    private final float levelEndX;
    private final float timeScale;
    private final List<SpeedChange> speedChanges;
    private final long durationMs;

    /** A verified speed change from an official level map. */
    public static final class SpeedChange {
        public final float x;
        public final float speedUnitsPerSecond;

        public SpeedChange(float x, float speedUnitsPerSecond) {
            this.x = x;
            this.speedUnitsPerSecond = speedUnitsPerSecond;
        }
    }

    public GeometryDashLevelTimeline(float levelStartX, float levelEndX,
                                     List<SpeedChange> speedChanges,
                                     float timeScale) {
        if (!Float.isFinite(levelStartX) || !Float.isFinite(levelEndX)
                || levelEndX <= levelStartX) {
            throw new IllegalArgumentException("Level X bounds are invalid.");
        }
        if (!Float.isFinite(timeScale) || timeScale <= 0f) {
            throw new IllegalArgumentException("Timeline scale must be positive.");
        }

        this.levelStartX = levelStartX;
        this.levelEndX = levelEndX;
        this.timeScale = timeScale;
        this.speedChanges = new ArrayList<>();
        if (speedChanges != null) {
            for (SpeedChange change : speedChanges) {
                if (change != null && Float.isFinite(change.x)
                        && Float.isFinite(change.speedUnitsPerSecond)
                        && change.speedUnitsPerSecond > 0f
                        && change.x >= levelStartX && change.x <= levelEndX) {
                    this.speedChanges.add(change);
                }
            }
        }
        Collections.sort(this.speedChanges,
                Comparator.comparingDouble(change -> change.x));
        this.durationMs = calculateTimeAtX(levelEndX);
    }

    /**
     * Converts an object category to the game's horizontal world speed.
     * These are the current classic speed-portal values in level units/second.
     */
    public static float speedForCategory(String category) {
        if ("SPEED_SLOW".equals(category)) return SLOW_SPEED_UNITS_PER_SECOND;
        if ("SPEED_NORMAL".equals(category)) return NORMAL_SPEED_UNITS_PER_SECOND;
        if ("SPEED_FAST".equals(category)) return FAST_SPEED_UNITS_PER_SECOND;
        if ("SPEED_VERY_FAST".equals(category)) return VERY_FAST_SPEED_UNITS_PER_SECOND;
        return Float.NaN;
    }

    public float getLevelStartX() {
        return levelStartX;
    }

    public float getLevelEndX() {
        return levelEndX;
    }

    public long getDurationMs() {
        return durationMs;
    }

    /** Converts a level-map coordinate to elapsed time, integrating speed zones. */
    public long timeAtX(float worldX) {
        if (!Float.isFinite(worldX)) return -1L;
        return calculateTimeAtX(Math.max(levelStartX, Math.min(levelEndX, worldX)));
    }

    /** Returns the expected input time before a hazard, clamped to level start. */
    public long timeBeforeX(float hazardWorldX, long leadMs) {
        long hazardTime = timeAtX(hazardWorldX);
        if (hazardTime < 0L) return -1L;
        return Math.max(0L, hazardTime - Math.max(0L, leadMs));
    }

    private long calculateTimeAtX(float targetX) {
        if (!Float.isFinite(targetX)) return -1L;

        float currentX = levelStartX;
        float currentSpeed = NORMAL_SPEED_UNITS_PER_SECOND;
        double elapsedSeconds = 0.0;

        for (SpeedChange change : speedChanges) {
            if (change.x <= currentX) {
                // A portal at the map start is active immediately.
                currentSpeed = change.speedUnitsPerSecond;
                continue;
            }
            if (change.x >= targetX) break;

            elapsedSeconds += (change.x - currentX) / currentSpeed;
            currentX = change.x;
            currentSpeed = change.speedUnitsPerSecond;
        }

        elapsedSeconds += Math.max(0f, targetX - currentX) / currentSpeed;
        double scaledMs = elapsedSeconds * 1000.0 * timeScale;
        if (!Double.isFinite(scaledMs) || scaledMs < 0.0) return -1L;
        return Math.round(scaledMs);
    }

    /**
     * Computes a shared correction factor from the measured Stereo Madness run.
     * If the reference map is unavailable, 1.0 keeps the raw game-unit timing.
     */
    public static float calibrationScale(GeometryDashLevelTimeline reference,
                                         long knownDurationMs) {
        if (reference == null || reference.durationMs <= 0L || knownDurationMs <= 0L) {
            return 1f;
        }
        double scale = knownDurationMs / (double) reference.durationMs;
        if (!Double.isFinite(scale) || scale < 0.25 || scale > 4.0) return 1f;
        return (float) scale;
    }

    /** Legacy linear helper retained for older tests and callers. */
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

    /** Legacy linear helper retained for older tests and callers. */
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
