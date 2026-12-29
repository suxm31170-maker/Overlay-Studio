package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class GeometryDashLevelTimelineTest {
    @Test
    public void mapsStartMiddleAndFinishToExpectedTimes() {
        assertEquals(0L, GeometryDashLevelTimeline.worldXToTimeMs(
                100f, 100f, 1100f, 89000L));
        assertEquals(44500L, GeometryDashLevelTimeline.worldXToTimeMs(
                600f, 100f, 1100f, 89000L));
        assertEquals(89000L, GeometryDashLevelTimeline.worldXToTimeMs(
                1100f, 100f, 1100f, 89000L));
    }

    @Test
    public void positionsOutsideTheLevelAreClamped() {
        assertEquals(0L, GeometryDashLevelTimeline.worldXToTimeMs(
                -100f, 100f, 1100f, 89000L));
        assertEquals(89000L, GeometryDashLevelTimeline.worldXToTimeMs(
                1200f, 100f, 1100f, 89000L));
    }

    @Test
    public void jumpCueIsPlacedBeforeHazardTime() {
        assertEquals(44320L,
                GeometryDashLevelTimeline.cueTimeBeforeHazardMs(
                        600f, 100f, 1100f, 89000L, 180L));
    }

    @Test
    public void invalidRangesReturnNegativeOne() {
        assertEquals(-1L, GeometryDashLevelTimeline.worldXToTimeMs(
                100f, 100f, 100f, 89000L));
        assertEquals(-1L, GeometryDashLevelTimeline.worldXToTimeMs(
                Float.NaN, 0f, 1000f, 89000L));
        assertTrue(GeometryDashLevelTimeline.cueTimeBeforeHazardMs(
                500f, 0f, 1000f, -1L, 180L) < 0L);
    }
}
