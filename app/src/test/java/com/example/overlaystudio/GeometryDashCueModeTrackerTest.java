package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeometryDashCueModeTrackerTest {
    @Test
    public void cubeModeIsSupportedAtLevelStart() {
        GeometryDashCueModeTracker tracker = new GeometryDashCueModeTracker();
        assertTrue(tracker.isCubeMode());
        assertEquals("", tracker.getManualModeLabel());
    }

    @Test
    public void shipPortalDisablesCuesUntilCubePortalReturns() {
        GeometryDashCueModeTracker tracker = new GeometryDashCueModeTracker();

        assertTrue(tracker.observePortalAction("MODE_SHIP"));
        assertFalse(tracker.isCubeMode());
        assertEquals("SHIP MODE", tracker.getManualModeLabel());

        assertTrue(tracker.observePortalAction("MODE_CUBE"));
        assertTrue(tracker.isCubeMode());
        assertEquals("", tracker.getManualModeLabel());
    }

    @Test
    public void everyUnimplementedModeIsManual() {
        String[] actions = {"MODE_BALL", "MODE_UFO", "MODE_WAVE", "MODE_CHANGE"};
        GeometryDashCueModeTracker tracker = new GeometryDashCueModeTracker();

        for (String action : actions) {
            assertTrue(tracker.observePortalAction(action));
            assertFalse(tracker.isCubeMode());
            assertTrue(tracker.getManualModeLabel().startsWith("UNKNOWN")
                    || tracker.getManualModeLabel().endsWith("MODE"));
            tracker.observePortalAction("MODE_CUBE");
        }
    }

    @Test
    public void ordinaryActionsDoNotChangeTheCurrentMode() {
        GeometryDashCueModeTracker tracker = new GeometryDashCueModeTracker();

        assertFalse(tracker.observePortalAction("PLAN_JUMP"));
        assertTrue(tracker.isCubeMode());

        tracker.observePortalAction("MODE_SHIP");
        assertFalse(tracker.observePortalAction("TAP_WHEN_ALIGNED"));
        assertFalse(tracker.isCubeMode());
    }

    @Test
    public void unknownModeDisablesGuidanceUntilAnExplicitCubePortal() {
        GeometryDashCueModeTracker tracker = new GeometryDashCueModeTracker();

        tracker.observePortalAction("MODE_CHANGE");
        assertFalse(tracker.isCubeMode());
        assertEquals("UNKNOWN MODE", tracker.getManualModeLabel());

        tracker.observePortalAction("MODE_CUBE");
        assertTrue(tracker.isCubeMode());
    }
}
