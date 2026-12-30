package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeometryDashTimingTest {
    @Test
    public void jumpCueIsPlacedBeforeTheSpikeUsingCurrentSpeed() {
        float cue = GeometryDashTiming.jumpCueWorldX(1000f, 311.58f);
        assertEquals(875.368f, cue, 0.01f);
    }

    @Test
    public void fasterScrollMovesJumpCueFurtherBeforeSpike() {
        float normal = GeometryDashTiming.jumpCueWorldX(1000f, 311.58f);
        float faster = GeometryDashTiming.jumpCueWorldX(1000f, 623.16f);
        assertTrue(faster < normal);
        assertEquals(400L, GeometryDashTiming.JUMP_CUE_LEAD_MS);
    }

    @Test
    public void speedEstimateTracksAnIncreaseAndSmoothsIt() {
        float speed = GeometryDashTiming.estimateSpeed(100f, 200f, 250L, 311.58f);
        assertEquals(342.5f, speed, 0.1f);
    }

    @Test
    public void invalidSpeedSamplesKeepTheLastEstimate() {
        float speed = GeometryDashTiming.estimateSpeed(100f, 90f, 250L, 400f);
        assertEquals(400f, speed, 0.001f);
    }

    @Test
    public void progressInterpolationMovesForwardBetweenSamples() {
        assertEquals(250f, GeometryDashTiming.advanceProgress(100f, 300f, 500L),
                0.001f);
        assertEquals(400f, GeometryDashTiming.advanceProgress(100f, 300f, 1000L),
                0.001f);
    }

    @Test
    public void normalizedProgressUsesTheCorrectSlowDefaultSpeed() {
        assertEquals(10f, GeometryDashProgressMotion.DEFAULT_NORMALIZED_UNITS_PER_SECOND,
                0.001f);
        assertEquals(110f, GeometryDashProgressMotion.advanceProgress(
                100f, 10f, 1000L, 120f, 1000f), 0.001f);
    }

    @Test
    public void normalizedProgressNeverMovesPastTheLatestHudReading() {
        assertEquals(100f, GeometryDashProgressMotion.advanceProgress(
                100f, 60f, 2500L, 100f, 1000f), 0.001f);
    }

    @Test
    public void normalizedSpeedEstimateSmoothsPercentageQuantization() {
        float speed = GeometryDashProgressMotion.estimateSpeed(100f, 120f, 1000L, 10f);
        assertEquals(12.5f, speed, 0.001f);
    }

    @Test
    public void adjacentSpikePiecesBecomeOneJumpCue() {
        java.util.List<Float> grouped = GeometryDashTiming.collapseSpikeClusters(
                java.util.Arrays.asList(300f, 330f, 360f, 480f, 510f));
        assertEquals(java.util.Arrays.asList(300f, 480f), grouped);
    }

    @Test
    public void spikeClustersAreSortedAndIgnoreInvalidValues() {
        java.util.List<Float> grouped = GeometryDashTiming.collapseSpikeClusters(
                java.util.Arrays.asList(500f, Float.NaN, 100f, 130f, 1000f));
        assertEquals(java.util.Arrays.asList(100f, 500f, 1000f), grouped);
    }

    @Test
    public void nearbySpikesOnDifferentRowsDoNotCollapseTogether() {
        java.util.List<GeometryDashTiming.SpikePosition> grouped =
                GeometryDashTiming.collapseSpikeClustersByLane(java.util.Arrays.asList(
                        new GeometryDashTiming.SpikePosition(100f, 0f),
                        new GeometryDashTiming.SpikePosition(100f, 40f),
                        new GeometryDashTiming.SpikePosition(130f, 0f),
                        new GeometryDashTiming.SpikePosition(130f, 40f),
                        new GeometryDashTiming.SpikePosition(500f, 0f)));
        assertEquals(3, grouped.size());
        assertEquals(100f, grouped.get(0).x, 0.001f);
        assertEquals(0f, grouped.get(0).y, 0.001f);
        assertEquals(100f, grouped.get(1).x, 0.001f);
        assertEquals(40f, grouped.get(1).y, 0.001f);
        assertEquals(500f, grouped.get(2).x, 0.001f);
    }

    @Test
    public void invalidCueInputsReturnNaN() {
        assertTrue(Float.isNaN(GeometryDashTiming.jumpCueWorldX(Float.NaN, 300f)));
        assertTrue(Float.isNaN(GeometryDashTiming.jumpCueWorldX(100f, 0f)));
    }
    @Test
    public void positionInterpolationStopsShortlyAfterSceneMotionStops() {
        float progress = GeometryDashTiming.advanceProgressWhileMoving(
                100f, 100f, 1000L, 5000L, 1800L, 500L);
        assertEquals(230f, progress, 0.001f);
    }

    @Test
    public void positionDoesNotAdvanceWithoutSceneMotionEvidence() {
        float progress = GeometryDashTiming.advanceProgressWhileMoving(
                100f, 100f, 1000L, 2000L, 0L, 500L);
        assertEquals(100f, progress, 0.001f);
    }

    @Test
    public void positionInterpolationContinuesWhenSceneIsStillMoving() {
        float progress = GeometryDashTiming.advanceProgressWhileMoving(
                100f, 100f, 1000L, 2000L, 1900L, 500L);
        assertEquals(200f, progress, 0.001f);
    }

    @Test
    public void visualProgressGateRejectsImplausibleJumps() {
        assertFalse(GeometryDashTiming.isPlausibleProgressAdvance(2f, 40f, 250L));
        assertTrue(GeometryDashTiming.isPlausibleProgressAdvance(2f, 3f, 250L));
    }

    @Test
    public void visualProgressGateRejectsStaleOrBackwardReadings() {
        assertFalse(GeometryDashTiming.isPlausibleProgressAdvance(10f, 9f, 500L));
        assertFalse(GeometryDashTiming.isPlausibleProgressAdvance(10f, 12f, 100L));
    }

}
