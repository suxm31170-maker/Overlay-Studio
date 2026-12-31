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
    public void interpolatesSmoothlyBetweenHudReadings() {
        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);
        assertTrue(timeline.start(0f, 1_000L));
        assertTrue(timeline.observe(1f, 2_000L));

        assertEquals(1_380L, timeline.getElapsedAt(2_500L));
        assertEquals(1_760L, timeline.getElapsedAt(3_200L));
    }

    @Test
    public void aNewProgressAnchorDoesNotTeleportTheDisplayedPosition() {
        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);
        assertTrue(timeline.start(0f, 1_000L));

        long positionBeforeObservation = timeline.getElapsedAt(2_000L);
        assertTrue(timeline.observe(1f, 2_000L));
        long positionAfterObservation = timeline.getElapsedAt(2_000L);

        assertEquals(positionBeforeObservation, positionAfterObservation);
        assertEquals(1_000L, positionAfterObservation);
    }

    @Test
    public void newHudProgressCorrectsPhaseWithoutSnapping() {
        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);
        assertTrue(timeline.start(0f, 1_000L));
        assertTrue(timeline.observe(1f, 2_000L));

        long beforeSecondObservation = timeline.getElapsedAt(2_900L);
        assertTrue(timeline.observe(2f, 2_900L));
        assertEquals(beforeSecondObservation, timeline.getElapsedAt(2_900L));
        assertEquals(2_597L, timeline.getElapsedAt(4_100L));
    }

    @Test
    public void correctionsNeverReverseTheTimeline() {
        GeometryDashProgressTimeline timeline = new GeometryDashProgressTimeline(80_000L);
        assertTrue(timeline.start(0f, 1_000L));
        assertTrue(timeline.observe(1f, 2_000L));

        long previous = timeline.getElapsedAt(2_500L);
        for (long time = 2_516L; time <= 3_200L; time += 16L) {
            long current = timeline.getElapsedAt(time);
            assertTrue("timeline reversed at " + time, current >= previous);
            previous = current;
        }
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
        assertEquals(1_760L, timeline.getElapsedAt(12_000L));
        assertEquals(3_093L, timeline.getElapsedAt(13_000L));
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
