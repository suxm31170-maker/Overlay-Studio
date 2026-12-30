package com.example.overlaystudio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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
    public static final long JUMP_CUE_LEAD_MS = 400L;
    public static final float INITIAL_JUMP_LEAD_SECONDS = JUMP_CUE_LEAD_MS / 1000f;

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

    /** Advances an anchored player position smoothly between OCR updates. */
    public static float advanceProgress(float anchorX, float speedUnitsPerSecond,
                                        long elapsedMs) {
        if (!Float.isFinite(anchorX) || !Float.isFinite(speedUnitsPerSecond)
                || speedUnitsPerSecond <= 0f || elapsedMs < 0L) {
            return Float.NaN;
        }
        long boundedElapsed = Math.min(elapsedMs, 3000L);
        return anchorX + clamp(speedUnitsPerSecond, 80f, 1200f)
                * boundedElapsed / 1000f;
    }

    /**
     * Interpolates only while the captured game scene is still moving.
     * A paused game or death screen therefore cannot keep pulling cues forward.
     */
    public static float advanceProgressWhileMoving(
            float anchorX, float speedUnitsPerSecond, long anchorAtMs,
            long nowMs, long lastSceneMotionAtMs, long motionGraceMs) {
        if (!Float.isFinite(anchorX) || !Float.isFinite(speedUnitsPerSecond)
                || speedUnitsPerSecond <= 0f || anchorAtMs <= 0L
                || nowMs < anchorAtMs) {
            return Float.NaN;
        }
        if (lastSceneMotionAtMs <= 0L || nowMs < lastSceneMotionAtMs) {
            return anchorX;
        }

        long grace = Math.max(0L, motionGraceMs);
        long motionDeadline = lastSceneMotionAtMs > Long.MAX_VALUE - grace
                ? Long.MAX_VALUE : lastSceneMotionAtMs + grace;
        long effectiveNow = Math.min(nowMs, motionDeadline);
        if (effectiveNow <= anchorAtMs) return anchorX;
        return advanceProgress(anchorX, speedUnitsPerSecond, effectiveNow - anchorAtMs);
    }

    /**
     * Rejects visual progress-bar jumps that are too large for the elapsed time.
     * This prevents a bright menu element or bad frame match from teleporting cues.
     */
    public static boolean isPlausibleProgressAdvance(
            float previousPercent, float currentPercent, long elapsedMs) {
        if (!Float.isFinite(previousPercent) || !Float.isFinite(currentPercent)
                || previousPercent < 0f || currentPercent > 100f
                || elapsedMs < 150L || currentPercent <= previousPercent) {
            return false;
        }
        float maximumDelta = Math.min(12f,
                Math.max(2f, 0.5f + elapsedMs * 0.015f));
        return currentPercent - previousPercent <= maximumDelta;
    }

    /**
     * Collapses adjacent spike objects into one jump cue. A triple spike is one
     * jump, not three independent taps. Grid spacing is 30 units; 35 joins
     * adjacent pieces without merging hazards separated by a full tile.
     */
    public static List<Float> collapseSpikeClusters(List<Float> positions) {
        List<Float> sorted = new ArrayList<>();
        if (positions == null || positions.isEmpty()) return sorted;
        for (Float value : positions) {
            if (value != null && Float.isFinite(value)) sorted.add(value);
        }
        Collections.sort(sorted);
        List<Float> result = new ArrayList<>();
        float clusterStart = Float.NaN;
        float previous = Float.NaN;
        for (float value : sorted) {
            if (!Float.isFinite(clusterStart) || value - previous > 35f) {
                if (Float.isFinite(clusterStart)) result.add(clusterStart);
                clusterStart = value;
            }
            previous = value;
        }
        if (Float.isFinite(clusterStart)) result.add(clusterStart);
        return result;
    }

    /** One imported spike object's position, including its vertical lane. */
    public static final class SpikePosition {
        public final float x;
        public final float y;

        public SpikePosition(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    private static final class SpikeCluster {
        final float firstX;
        float lastX;
        float yTotal;
        int count;

        SpikeCluster(SpikePosition first) {
            firstX = first.x;
            lastX = first.x;
            yTotal = first.y;
            count = 1;
        }

        float averageY() {
            return yTotal / count;
        }

        void add(SpikePosition position) {
            lastX = position.x;
            yTotal += position.y;
            count++;
        }
    }

    /**
     * Combines adjacent spike tiles only when they occupy the same vertical
     * lane. Nearby spikes on separate platform heights remain separate cues.
     */
    public static List<SpikePosition> collapseSpikeClustersByLane(
            List<SpikePosition> positions) {
        List<SpikePosition> sorted = new ArrayList<>();
        if (positions == null || positions.isEmpty()) return sorted;
        for (SpikePosition position : positions) {
            if (position != null && Float.isFinite(position.x)
                    && Float.isFinite(position.y)) {
                sorted.add(position);
            }
        }
        Collections.sort(sorted, (left, right) -> {
            int xOrder = Float.compare(left.x, right.x);
            return xOrder != 0 ? xOrder : Float.compare(left.y, right.y);
        });

        List<SpikeCluster> clusters = new ArrayList<>();
        for (SpikePosition position : sorted) {
            SpikeCluster best = null;
            float bestVerticalDifference = Float.POSITIVE_INFINITY;
            for (SpikeCluster cluster : clusters) {
                float horizontalGap = position.x - cluster.lastX;
                float verticalDifference = Math.abs(position.y - cluster.averageY());
                if (horizontalGap >= 0f && horizontalGap <= 35f
                        && verticalDifference <= 15f
                        && verticalDifference < bestVerticalDifference) {
                    best = cluster;
                    bestVerticalDifference = verticalDifference;
                }
            }
            if (best == null) {
                clusters.add(new SpikeCluster(position));
            } else {
                best.add(position);
            }
        }

        List<SpikePosition> result = new ArrayList<>();
        for (SpikeCluster cluster : clusters) {
            result.add(new SpikePosition(cluster.firstX, cluster.averageY()));
        }
        Collections.sort(result, (left, right) -> {
            int xOrder = Float.compare(left.x, right.x);
            return xOrder != 0 ? xOrder : Float.compare(left.y, right.y);
        });
        return result;
    }

    private static boolean validSpeed(float value) {
        return Float.isFinite(value) && value > 0f;
    }

    private static float clamp(float value, float minimum, float maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
