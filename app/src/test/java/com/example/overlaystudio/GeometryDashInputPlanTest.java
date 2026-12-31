package com.example.overlaystudio;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class GeometryDashInputPlanTest {
    @Test
    public void parsesTapAndHoldTransitionsIntoPositionCues() {
        String plan = "LEVEL 1\n"
                + "input=10,1\n"
                + "input=12,0\n"
                + "input=20,1\n"
                + "input=28,0\n"
                + "input=30,1\n"
                + "input=32,0\n";

        List<GeometryDashInputPlan.Cue> cues =
                GeometryDashInputPlan.parsePlan(plan, 1, 0f, 1000f);

        assertNotNull(cues);
        assertEquals(3, cues.size());
        assertEquals("TAP", cues.get(0).type);
        assertEquals(312.5f, cues.get(0).x, 0.01f);
        assertEquals(42L, cues.get(0).timeMs);
        assertEquals("HOLD", cues.get(1).type);
        assertEquals(625f, cues.get(1).startX, 0.01f);
        assertEquals(875f, cues.get(1).endX, 0.01f);
        assertEquals(83L, cues.get(1).timeMs);
        assertEquals(117L, cues.get(1).endTimeMs);
        assertEquals("TAP", cues.get(2).type);
        assertEquals(125L, cues.get(2).timeMs);
    }

    @Test
    public void bundledSchedulesHaveNormalizedBoundsWithoutGameMapFiles() {
        float[] bounds = GeometryDashInputPlan.getDefaultLevelBounds();
        assertEquals(0f, bounds[0], 0.001f);
        assertEquals(1000f, bounds[1], 0.001f);
    }

    @Test
    public void mapsBundledPlanAcrossNormalizedProgressRange() {
        String plan = "LEVEL 1\ninput=10,1\ninput=12,0\n"
                + "input=30,1\ninput=32,0\n";
        List<GeometryDashInputPlan.Cue> cues = GeometryDashInputPlan.parsePlan(
                plan, 1, GeometryDashInputPlan.DEFAULT_MINIMUM_X,
                GeometryDashInputPlan.DEFAULT_MAXIMUM_X);
        assertNotNull(cues);
        assertEquals(2, cues.size());
        assertEquals(312.5f, cues.get(0).x, 0.01f);
        assertEquals(937.5f, cues.get(1).x, 0.01f);
    }

    @Test
    public void mapsLivePercentToReferencePlanElapsedTime() {
        assertEquals(0L, GeometryDashInputPlan.elapsedAtProgressPercent(80000L, 0f));
        assertEquals(40000L, GeometryDashInputPlan.elapsedAtProgressPercent(80000L, 50f));
        assertEquals(80000L, GeometryDashInputPlan.elapsedAtProgressPercent(80000L, 100f));
        assertEquals(0L, GeometryDashInputPlan.elapsedAtProgressPercent(80000L, -5f));
        assertEquals(-1L, GeometryDashInputPlan.elapsedAtProgressPercent(0L, 50f));
    }

    @Test
    public void timelineKeepsScrollingWithoutFreshOcrProgress() {
        assertEquals(2500L, GeometryDashInputPlan.elapsedAtRunTime(
                100000L, 1000L, 3500L, -1f, 0L));
    }

    @Test
    public void acceptedProgressCanCorrectTheClockForward() {
        assertEquals(60000L, GeometryDashInputPlan.elapsedAtRunTime(
                100000L, 1000L, 20000L, 60f, 15000L));
    }

    @Test
    public void staleOcrDoesNotStopTimeBasedScrolling() {
        assertEquals(19000L, GeometryDashInputPlan.elapsedAtRunTime(
                100000L, 1000L, 20000L, 35f, 500L));
    }

    @Test
    public void futureProgressSampleIsIgnored() {
        assertEquals(19000L, GeometryDashInputPlan.elapsedAtRunTime(
                100000L, 1000L, 20000L, 80f, 21000L));
    }

    @Test
    public void timelineClampsAtPlanDuration() {
        assertEquals(100000L, GeometryDashInputPlan.elapsedAtRunTime(
                100000L, 1000L, 250000L, -1f, 0L));
    }

    @Test
    public void invalidRunClockDoesNotInventElapsedTime() {
        assertEquals(-1L, GeometryDashInputPlan.elapsedAtRunTime(
                100000L, 0L, 20000L, 50f, 15000L));
    }

    @Test
    public void parsesExactPlanRuntimeFromLastPhysicsTick() {
        String plan = "LEVEL 1\n"
                + "input=10,1\n"
                + "input=12,0\n"
                + "input=30,1\n"
                + "input=32,0\n"
                + "LEVEL 2\n"
                + "input=100,1\n"
                + "input=200,0\n";
        assertEquals(133L, GeometryDashInputPlan.parsePlanDurationMs(plan, 1));
        assertEquals(833L, GeometryDashInputPlan.parsePlanDurationMs(plan, 2));
    }

    @Test
    public void selectsOnlyRequestedLevelSection() {
        String plans = "LEVEL 1\ninput=1,1\ninput=3,0\n"
                + "LEVEL 2\ninput=10,1\ninput=12,0\n";
        List<GeometryDashInputPlan.Cue> cues =
                GeometryDashInputPlan.parsePlan(plans, 2, 0f, 100f);
        assertNotNull(cues);
        assertEquals(1, cues.size());
        assertEquals("TAP", cues.get(0).type);
        assertEquals(83.3333f, cues.get(0).x, 0.01f);
    }

    @Test
    public void rejectsMalformedOrMissingPlanSections() {
        assertNull(GeometryDashInputPlan.parsePlan(
                "LEVEL 1\ninput=wrong\n", 1, 0f, 100f));
        assertNull(GeometryDashInputPlan.parsePlan(
                "LEVEL 2\ninput=1,1\ninput=2,0\n", 1, 0f, 100f));
    }

    @Test
    public void rejectsUnreleasedOrRepeatedPressTransitions() {
        assertNull(GeometryDashInputPlan.parsePlan(
                "LEVEL 1\ninput=1,1\ninput=2,1\ninput=3,0\n",
                1, 0f, 100f));
        assertNull(GeometryDashInputPlan.parsePlan(
                "LEVEL 1\ninput=1,1\ninput=3,1\n", 1, 0f, 100f));
    }
    @Test
    public void preservesFinalPressWhenReferencePlanEndsWhileHeld() {
        String plan = "LEVEL 8\ninput=10,1\ninput=12,0\ninput=20,1\n";
        List<GeometryDashInputPlan.Cue> cues =
                GeometryDashInputPlan.parsePlan(plan, 8, 0f, 100f);
        assertNotNull(cues);
        assertEquals(2, cues.size());
        assertEquals("TAP", cues.get(1).type);
        assertEquals(100f, cues.get(1).x, 0.01f);
    }

}
