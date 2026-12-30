package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeometryDashRunStartDetectorTest {
    @Test
    public void zeroPercentAloneDoesNotStartTheClock() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(0, 1000L));
        assertEquals(0L, detector.observe(0, 1300L));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void increasingHudProgressConfirmsRunAndUsesFirstReadingTime() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(0, 1000L));
        assertEquals(1000L, detector.observe(1, 1300L));
        assertTrue(detector.hasStarted());
        assertEquals(0, detector.getStartPercent());
    }

    @Test
    public void allowsSmallInitialProgressWhenFirstOcrReadingMissesZero() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(2, 2000L));
        assertEquals(2000L, detector.observe(4, 2400L));
        assertTrue(detector.hasStarted());
        assertEquals(2, detector.getStartPercent());
    }

    @Test
    public void menuNumbersAboveTheOpeningPercentDoNotStartRun() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(12, 1000L));
        assertEquals(0L, detector.observe(13, 1300L));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void staleCandidateDoesNotConfirmALaterReading() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(0, 1000L));
        assertEquals(0L, detector.observe(1, 8000L));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void startedDetectorDoesNotReportAnotherStart() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(0, 1000L));
        assertEquals(1000L, detector.observe(1, 2000L));
        assertEquals(0L, detector.observe(2, 3000L));
        assertTrue(detector.hasStarted());
    }

    @Test
    public void resetClearsThePendingStart() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        detector.observe(0, 1000L);
        detector.reset();

        assertEquals(0L, detector.observe(1, 1300L));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void invalidReadingsAreIgnored() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(-1, 1000L));
        assertEquals(0L, detector.observe(101, 1000L));
        assertEquals(0L, detector.observe(0, 0L));
        assertFalse(detector.hasStarted());
    }
}
