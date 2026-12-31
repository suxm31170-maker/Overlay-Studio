package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeometryDashProgressTimelineTest {
    @Test
    public void startsAtTheObservedProgressPosition() {
        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);

        assertTrue(timeline.start(12f, 5_000L));
        assertEquals(9_600L, timeline.getElapsedAt(5_000L));
    }

    @Test
    public void interpolatesBetweenLiveProgressAnchors() {
        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);
        assertTrue(timeline.start(0f, 1_000L));
        assertTrue(timeline.observe(1f, 2_000L));

        assertEquals(1_200L, timeline.getElapsedAt(2_500L));
    }

    @Test
    public void newHudProgressCorrectsTheAbsoluteCuePosition() {
        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);
        assertTrue(timeline.start(0f, 1_000L));
        assertTrue(timeline.observe(1f, 2_000L));
        assertTrue(timeline.observe(2f, 2_900L));

        assertEquals(1_600L, timeline.getElapsedAt(2_900L));
    }

    @Test
    public void timelineStopsAdvancingAfterProgressStalls() {
        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);
        assertTrue(timeline.start(0f, 1_000L));

        assertEquals(1_200L, timeline.getElapsedAt(3_000L));
        assertEquals(1_200L, timeline.getElapsedAt(8_000L));
        assertTrue(timeline.isPausedAt(8_000L));
    }

    @Test
    public void resumingAfterPauseDoesNotTreatPauseDurationAsGameSpeed() {
        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);
        assertTrue(timeline.start(0f, 1_000L));
        assertTrue(timeline.observe(1f, 2_000L));
        assertTrue(timeline.observe(3f, 12_000L));

        assertEquals(2_400L, timeline.getElapsedAt(12_000L));
        assertEquals(3_200L, timeline.getElapsedAt(13_000L));
    }

    @Test
    public void confirmedRestartReturnsCuePositionNearTheBeginning() {
        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);
        assertTrue(timeline.start(42f, 20_000L));
        assertEquals(33_600L, timeline.getElapsedAt(20_000L));

        assertTrue(timeline.start(1f, 30_000L));
        assertEquals(800L, timeline.getElapsedAt(30_000L));
    }

    @Test
    public void ignoresBackwardAndOutOfOrderProgressSamples() {
        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);
        assertTrue(timeline.start(20f, 5_000L));

        assertFalse(timeline.observe(19f, 6_000L));
        assertFalse(timeline.observe(21f, 4_000L));
        assertEquals(16_000L, timeline.getElapsedAt(5_000L));
    }

    @Test
    public void clampsAtEndOfReferenceSchedule() {
        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);
        assertTrue(timeline.start(99f, 5_000L));
        assertTrue(timeline.observe(100f, 6_000L));

        assertEquals(80_000L, timeline.getElapsedAt(20_000L));
        assertFalse(timeline.isPausedAt(20_000L));
    }

    @Test
    public void rejectsInvalidDurationAndSamples() {
        boolean threw = false;
        try {
            new GeometryDashProgressTimeline(0L);
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        assertTrue(threw);

        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);
        assertFalse(timeline.start(Float.NaN, 1_000L));
        assertFalse(timeline.start(101f, 1_000L));
        assertFalse(timeline.start(0f, 0L));
    }
}
