package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeometryDashRunStartDetectorTest {
    @Test
    public void zeroPercentAloneDoesNotStartTheClock() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(0, 1000L, false));
        assertEquals(0L, detector.observe(0, 1300L, false));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void increasingHudProgressWithoutSceneMotionDoesNotStart() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(0, 1000L, false));
        assertEquals(0L, detector.observe(1, 1300L, false));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void sceneMotionWithoutIncreasingHudProgressDoesNotStart() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(0, 1000L, true));
        assertEquals(0L, detector.observe(0, 1300L, true));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void requiresBothIncreasingHudProgressAndRecentSceneMotion() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(0, 1000L, false));
        assertEquals(1000L, detector.observe(1, 1300L, true));
        assertTrue(detector.hasStarted());
        assertEquals(0, detector.getStartPercent());
    }

    @Test
    public void allowsSmallInitialProgressWhenOcrStartsLate() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(4, 2000L, false));
        assertEquals(2000L, detector.observe(5, 2400L, true));
        assertTrue(detector.hasStarted());
        assertEquals(4, detector.getStartPercent());
    }

    @Test
    public void menuNumbersAboveTheOpeningPercentDoNotStartRun() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(12, 1000L, true));
        assertEquals(0L, detector.observe(13, 1300L, true));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void staleCandidateCannotConfirmALaterRun() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(0, 1000L, false));
        assertEquals(0L, detector.observe(1, 3100L, true));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void startedDetectorDoesNotReportAnotherStart() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(0, 1000L, false));
        assertEquals(1000L, detector.observe(1, 2000L, true));
        assertEquals(0L, detector.observe(2, 3000L, true));
        assertTrue(detector.hasStarted());
    }

    @Test
    public void resetClearsThePendingStart() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        detector.observe(0, 1000L, false);
        detector.reset();

        assertEquals(0L, detector.observe(1, 1300L, true));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void invalidReadingsAreIgnored() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(-1, 1000L, true));
        assertEquals(0L, detector.observe(101, 1000L, true));
        assertEquals(0L, detector.observe(0, 0L, true));
        assertFalse(detector.hasStarted());
    }
}
