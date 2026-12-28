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
        assertEquals("HOLD", cues.get(1).type);
        assertEquals(625f, cues.get(1).startX, 0.01f);
        assertEquals(875f, cues.get(1).endX, 0.01f);
        assertEquals("TAP", cues.get(2).type);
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
        String plan = "LEVEL 8\\ninput=10,1\\ninput=12,0\\ninput=20,1\\n";
        List<GeometryDashInputPlan.Cue> cues =
                GeometryDashInputPlan.parsePlan(plan, 8, 0f, 100f);
        assertNotNull(cues);
        assertEquals(2, cues.size());
        assertEquals("TAP", cues.get(1).type);
        assertEquals(100f, cues.get(1).x, 0.01f);
    }

}
