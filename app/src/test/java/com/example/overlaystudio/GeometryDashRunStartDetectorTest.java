package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeometryDashRunStartDetectorTest {
    @Test
    public void menuPercentagesCannotStartWithoutMatchingGameplayHudOrSceneMotion() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(0, 1000L, false));
        assertEquals(0L, detector.observe(1, 1300L, false));
        assertEquals(0L, detector.observe(2, 1600L, false));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void matchingHudMustBeObservedTwiceBeforeStart() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(1, 1000L, true));
        assertFalse(detector.hasStarted());
        assertEquals(1250L, detector.observe(1, 1250L, true));
        assertTrue(detector.hasStarted());
        assertEquals(1, detector.getStartPercent());
    }

    @Test
    public void increasingPercentWithMatchingHudConfirmsRun() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(2, 1000L, true));
        assertEquals(1250L, detector.observe(3, 1250L, true));
        assertTrue(detector.hasStarted());
        assertEquals(3, detector.getStartPercent());
    }

    @Test
    public void largePercentJumpMustNotConfirmImmediately() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(1, 1000L, true));
        assertEquals(0L, detector.observe(8, 1250L, true));
        assertFalse(detector.hasStarted());
        assertEquals(1500L, detector.observe(8, 1500L, true));
        assertTrue(detector.hasStarted());
        assertEquals(8, detector.getStartPercent());
    }

    @Test
    public void candidateExpiresAfterConfirmationWindow() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(1, 1000L, true));
        assertEquals(0L, detector.observe(2, 2600L, true));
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

    @Test
    public void sceneMotionAloneCannotStartTheTimeline() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        detector.observeSceneMotion(-2, 1000L);
        detector.observeSceneMotion(-3, 1100L);
        detector.observeSceneMotion(-1, 1200L);
        detector.observeSceneMotion(-4, 1300L);

        assertTrue(detector.hasRecentSceneMotion(1300L));
        assertFalse(detector.hasStarted());
    }

    @Test
    public void lowOcrPercentageCanUseRecentSceneMotionWhenHudBarMisses() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        detector.observeSceneMotion(-2, 1000L);
        detector.observeSceneMotion(-3, 1100L);
        detector.observeSceneMotion(-1, 1200L);
        detector.observeSceneMotion(-4, 1300L);

        assertEquals(0L, detector.observe(3, 1325L, false));
        assertEquals(1550L, detector.observe(4, 1550L, false));
        assertTrue(detector.hasStarted());
    }

    @Test
    public void briefMenuScrollCannotStartTheTimeline() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        for (int i = 0; i < 4; i++) {
            assertEquals(0L, detector.observeSceneMotion(-2, 1000L + i * 100L));
        }

        assertFalse(detector.hasStarted());
    }

    @Test
    public void twoDedicatedHudPercentageReadingsConfirmStartWithoutBarAgreement() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        assertEquals(0L, detector.observe(0, 1000L, true));
        assertEquals(1250L, detector.observe(1, 1250L, true));
        assertTrue(detector.hasStarted());
        assertEquals(1, detector.getStartPercent());
    }

    @Test
    public void sustainedCameraScrollingStartsWithoutHudOcr() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        long detectedAt = 0L;
        for (int i = 0; i < 9; i++) {
            long result = detector.observeSceneMotion(-2, 1000L + i * 100L);
            if (result > 0L) detectedAt = result;
        }

        assertEquals(1000L, detectedAt);
        assertTrue(detector.hasStarted());
        assertEquals(0, detector.getStartPercent());
    }

    @Test
    public void sceneMotionDirectionChangeStartsANewCandidate() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        detector.observeSceneMotion(-2, 1000L);
        detector.observeSceneMotion(-2, 1100L);
        detector.observeSceneMotion(2, 1200L);
        detector.observeSceneMotion(2, 1300L);
        detector.observeSceneMotion(2, 1400L);
        detector.observeSceneMotion(2, 1500L);

        assertFalse(detector.hasStarted());
        assertTrue(detector.hasRecentSceneMotion(1500L));
    }

    @Test
    public void sceneMotionGapBreaksCandidateSequence() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        detector.observeSceneMotion(-2, 1000L);
        detector.observeSceneMotion(-2, 1100L);
        detector.observeSceneMotion(-2, 1500L);
        detector.observeSceneMotion(-2, 1600L);
        detector.observeSceneMotion(-2, 1700L);
        detector.observeSceneMotion(-2, 1800L);

        assertTrue(detector.hasRecentSceneMotion(1800L));
    }

    @Test
    public void intermittentMissDoesNotImmediatelyBreakSceneMotionSequence() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        detector.observeSceneMotion(-2, 1000L);
        detector.observeSceneMotion(0, 1100L);
        detector.observeSceneMotion(-2, 1200L);
        detector.observeSceneMotion(-2, 1300L);
        detector.observeSceneMotion(-2, 1400L);

        assertTrue(detector.hasRecentSceneMotion(1400L));
    }

    @Test
    public void oldSceneMotionCannotCorroborateCurrentProgress() {
        GeometryDashRunStartDetector detector = new GeometryDashRunStartDetector();

        detector.observeSceneMotion(-2, 1000L);
        detector.observeSceneMotion(-2, 1100L);
        detector.observeSceneMotion(-2, 1200L);
        detector.observeSceneMotion(-2, 1300L);

        assertFalse(detector.hasRecentSceneMotion(2500L));
        assertEquals(0L, detector.observe(3, 2500L, false));
        assertFalse(detector.hasStarted());
    }
}
