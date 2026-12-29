package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class GeometryDashProgressStabilizerTest {
    private static final long STALE_AFTER_MS = 1800L;

    @Test
    public void acceptsPlausibleForwardProgressAndRejectsAnOcrTeleport() {
        GeometryDashProgressStabilizer tracker = new GeometryDashProgressStabilizer();

        assertEquals(12, tracker.observe(12, 1000L, STALE_AFTER_MS));
        assertEquals(13, tracker.observe(13, 1350L, STALE_AFTER_MS));
        assertEquals(13, tracker.observe(74, 1700L, STALE_AFTER_MS));
        assertEquals(74, tracker.observe(74, 8000L, STALE_AFTER_MS));
    }

    @Test
    public void ignoresAnIsolatedBackwardOcrMistake() {
        GeometryDashProgressStabilizer tracker = new GeometryDashProgressStabilizer();
        tracker.observe(68, 1000L, STALE_AFTER_MS);

        assertEquals(68, tracker.observe(6, 1350L, STALE_AFTER_MS));
        assertEquals(69, tracker.observe(69, 1700L, STALE_AFTER_MS));
        assertEquals(1700L, tracker.getLastAcceptedAt());
    }

    @Test
    public void confirmsARealRestartWithTwoNearbyLowReadings() {
        GeometryDashProgressStabilizer tracker = new GeometryDashProgressStabilizer();
        tracker.observe(82, 1000L, STALE_AFTER_MS);

        assertEquals(82, tracker.observe(2, 1350L, STALE_AFTER_MS));
        assertEquals(1, tracker.observe(1, 1700L, STALE_AFTER_MS));
        assertEquals(1700L, tracker.getLastAcceptedAt());
    }

    @Test
    public void confirmsADeathAndRetryDuringTheFirstFewPercent() {
        GeometryDashProgressStabilizer tracker = new GeometryDashProgressStabilizer();
        tracker.observe(4, 1000L, STALE_AFTER_MS);

        assertEquals(4, tracker.observe(0, 1300L, STALE_AFTER_MS));
        assertEquals(1, tracker.observe(1, 1600L, STALE_AFTER_MS));
        assertTrue(tracker.wasLastObservationReset());
        assertEquals(1600L, tracker.getLastAcceptedAt());
    }

    @Test
    public void confirmsRetryWhenProgressWasOnlyOnePercentAndReturnsToOne() {
        GeometryDashProgressStabilizer tracker = new GeometryDashProgressStabilizer();
        tracker.observe(1, 1000L, STALE_AFTER_MS);

        assertEquals(1, tracker.observe(0, 1300L, STALE_AFTER_MS));
        assertTrue(!tracker.wasLastObservationReset());
        assertEquals(1, tracker.observe(1, 1600L, STALE_AFTER_MS));
        assertTrue(tracker.wasLastObservationReset());
        assertEquals(1600L, tracker.getLastAcceptedAt());
    }

    @Test
    public void staleEstimateDoesNotAcceptAnImpossibleForwardTeleport() {
        GeometryDashProgressStabilizer tracker = new GeometryDashProgressStabilizer();
        tracker.observe(10, 1000L, STALE_AFTER_MS);

        assertEquals(10, tracker.observe(99, 3000L, STALE_AFTER_MS));
    }

    @Test
    public void resetClearsThePreviousEstimateAndPendingRestart() {
        GeometryDashProgressStabilizer tracker = new GeometryDashProgressStabilizer();
        tracker.observe(57, 1000L, STALE_AFTER_MS);
        tracker.observe(2, 1300L, STALE_AFTER_MS);

        tracker.reset();

        assertEquals(0, tracker.observe(0, 1600L, STALE_AFTER_MS));
        assertTrue(tracker.getLastAcceptedAt() == 1600L);
    }

    @Test
    public void invalidValuesDoNotChangeTheEstimate() {
        GeometryDashProgressStabilizer tracker = new GeometryDashProgressStabilizer();
        tracker.observe(35, 1000L, STALE_AFTER_MS);

        assertEquals(35, tracker.observe(-1, 1300L, STALE_AFTER_MS));
        assertEquals(35, tracker.observe(101, 1600L, STALE_AFTER_MS));
    }
}
