package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeometryDashRunStartDetectorTest {
    @Test
    public void menuPercentagesCannotStartWithoutMatchingGameplayHud() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();
        assertEquals(0L, detector.observe(0, 1000L, false));
        assertEquals(0L, detector.observe(1, 1300L, false));
        assertEquals(0L, detector.observe(2, 1600L, false));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void fixedMatchingPreviewPercentCannotStart() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();
        assertEquals(0L, detector.observe(1, 1000L, true));
        assertEquals(0L, detector.observe(1, 1250L, true));
        assertEquals(0L, detector.observe(1, 1500L, true));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void increasingMatchedHudProgressConfirmsTheRun() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();
        assertEquals(0L, detector.observe(1, 1000L, true));
        assertEquals(1250L, detector.observe(2, 1250L, true));
        assertTrue(detector.hasStarted());
        assertEquals(1, detector.getStartPercent());
    }

    @Test
    public void lateOcrStartCanConfirmWithSmallIncreasingStep() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();
        assertEquals(0L, detector.observe(8, 1000L, true));
        assertEquals(1250L, detector.observe(9, 1250L, true));
        assertTrue(detector.hasStarted());
        assertEquals(8, detector.getStartPercent());
    }

    @Test
    public void largePercentJumpMustNotConfirmImmediately() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();
        assertEquals(0L, detector.observe(1, 1000L, true));
        assertEquals(0L, detector.observe(8, 1250L, true));
        assertFalse(detector.hasStarted());
        assertEquals(1500L, detector.observe(9, 1500L, true));
        assertTrue(detector.hasStarted());
        assertEquals(8, detector.getStartPercent());
    }

    @Test
    public void candidateExpiresAfterConfirmationWindow() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();
        assertEquals(0L, detector.observe(1, 1000L, true));
        assertEquals(0L, detector.observe(2, 3000L, true));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void resetClearsPendingHudConfirmation() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();
        detector.observe(1, 1000L, true);
        detector.reset();
        assertEquals(0L, detector.observe(2, 1300L, true));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void invalidPercentagesAreIgnored() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();
        assertEquals(0L, detector.observe(-1, 1000L, true));
        assertEquals(0L, detector.observe(101, 1000L, true));
        assertEquals(0L, detector.observe(0, 0L, true));
        assertFalse(detector.hasStarted());
    }
}
