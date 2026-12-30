package com.example.overlaystudio;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class GeometryDashLevelTimelineTest {
    @Test
    public void mapsCoordinatesWithNormalSpeed() {
        GeometryDashLevelTimeline timeline = new GeometryDashLevelTimeline(
                100f, 1100f, Collections.emptyList(), 1f);
        assertEquals(0L, timeline.timeAtX(100f));
        assertEquals(1605L, timeline.timeAtX(600f));
        assertEquals(3209L, timeline.getDurationMs());
    }

    @Test
    public void integratesSlowSpeedPortalAfterItsPosition() {
        GeometryDashLevelTimeline timeline = new GeometryDashLevelTimeline(
                0f, 1200f,
                Collections.singletonList(new GeometryDashLevelTimeline.SpeedChange(
                        600f, GeometryDashLevelTimeline.SLOW_SPEED_UNITS_PER_SECOND)),
                1f);
        long atPortal = Math.round(600000.0 / 311.58);
        long finish = atPortal + Math.round(600000.0 / 251.16);

        assertEquals(atPortal, timeline.timeAtX(600f));
        assertEquals(finish, timeline.getDurationMs());
        assertTrue(timeline.getDurationMs() > Math.round(1200000.0 / 311.58));
    }

    @Test
    public void laterSpeedPortalsReplaceEarlierSpeed() {
        GeometryDashLevelTimeline timeline = new GeometryDashLevelTimeline(
                0f, 1500f, Arrays.asList(
                        new GeometryDashLevelTimeline.SpeedChange(
                                500f, GeometryDashLevelTimeline.SLOW_SPEED_UNITS_PER_SECOND),
                        new GeometryDashLevelTimeline.SpeedChange(
                                1000f, GeometryDashLevelTimeline.FAST_SPEED_UNITS_PER_SECOND)),
                1f);

        long expected = Math.round(
                500000.0 / 311.58
                        + 500000.0 / 251.16
                        + 500000.0 / 387.42);
        assertEquals(expected, timeline.getDurationMs());
    }

    @Test
    public void portalAtStartChangesSpeedImmediately() {
        GeometryDashLevelTimeline timeline = new GeometryDashLevelTimeline(
                100f, 1100f,
                Collections.singletonList(new GeometryDashLevelTimeline.SpeedChange(
                        100f, GeometryDashLevelTimeline.VERY_FAST_SPEED_UNITS_PER_SECOND)),
                1f);
        assertEquals(Math.round(1000000.0 / 468.0), timeline.getDurationMs());
    }

    @Test
    public void calibrationMatchesTheKnownReferenceRuntime() {
        GeometryDashLevelTimeline reference = new GeometryDashLevelTimeline(
                0f, 31158f, Collections.emptyList(), 1f);
        float scale = GeometryDashLevelTimeline.calibrationScale(reference, 89000L);
        GeometryDashLevelTimeline calibrated = new GeometryDashLevelTimeline(
                0f, 31158f, Collections.emptyList(), scale);
        assertEquals(89000L, calibrated.getDurationMs());
    }

    @Test
    public void hazardLeadSubtractsMillisecondsAndClampsAtStart() {
        GeometryDashLevelTimeline timeline = new GeometryDashLevelTimeline(
                0f, 3115.8f, Collections.emptyList(), 1f);
        assertEquals(9600L, timeline.timeBeforeX(
                3115.8f, GeometryDashTiming.JUMP_CUE_LEAD_MS));
        assertEquals(0L, timeline.timeBeforeX(
                10f, GeometryDashTiming.JUMP_CUE_LEAD_MS));
    }

    @Test
    public void outsideCoordinatesAreClamped() {
        GeometryDashLevelTimeline timeline = new GeometryDashLevelTimeline(
                100f, 1100f, Collections.emptyList(), 1f);
        assertEquals(0L, timeline.timeAtX(-100f));
        assertEquals(timeline.getDurationMs(), timeline.timeAtX(1500f));
    }

    @Test
    public void invalidInputsAreRejected() {
        boolean threw = false;
        try {
            new GeometryDashLevelTimeline(10f, 10f, Collections.emptyList(), 1f);
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        assertTrue(threw);
        assertTrue(Float.isNaN(GeometryDashLevelTimeline.speedForCategory("UNKNOWN")));
    }

    @Test
    public void legacyLinearConversionStillClampsAndValidates() {
        assertEquals(44500L, GeometryDashLevelTimeline.worldXToTimeMs(
                600f, 100f, 1100f, 89000L));
        assertEquals(89000L, GeometryDashLevelTimeline.worldXToTimeMs(
                1500f, 100f, 1100f, 89000L));
        assertEquals(-1L, GeometryDashLevelTimeline.worldXToTimeMs(
                100f, 100f, 100f, 89000L));
    }
}
