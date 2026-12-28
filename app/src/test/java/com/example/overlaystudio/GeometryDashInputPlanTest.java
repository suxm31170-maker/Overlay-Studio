package com.example.overlaystudio;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class GeometryDashInputPlanTest {
    @Test
    public void parsesTapAndHoldTransitionsIntoPositionCues() throws Exception {
        String plan = "LEVEL 1\n"
                + "input=10,1\n"
                + "input=12,0\n"
                + "input=20,1\n"
                + "input=28,0\n"
                + "input=30,1\n"
                + "input=32,0\n";

        JSONArray events = GeometryDashInputPlan.parsePlan(plan, 1, 0f, 1000f);

        assertNotNull(events);
        assertEquals(3, events.length());

        JSONObject first = events.getJSONObject(0);
        assertEquals("TAP", first.getString("cueType"));
        assertEquals(312.5f, (float) first.getDouble("x"), 0.01f);

        JSONObject second = events.getJSONObject(1);
        assertEquals("HOLD", second.getString("cueType"));
        assertEquals(625f, (float) second.getDouble("startX"), 0.01f);
        assertEquals(875f, (float) second.getDouble("endX"), 0.01f);

        JSONObject third = events.getJSONObject(2);
        assertEquals("TAP", third.getString("cueType"));
    }

    @Test
    public void selectsOnlyRequestedLevelSection() throws Exception {
        String plans = "LEVEL 1\ninput=1,1\ninput=3,0\n"
                + "LEVEL 2\ninput=10,1\ninput=12,0\n";
        JSONArray events = GeometryDashInputPlan.parsePlan(plans, 2, 0f, 100f);
        assertNotNull(events);
        assertEquals(1, events.length());
        assertEquals(10L, events.getJSONObject(0).getLong("pressTick"));
    }

    @Test
    public void rejectsMalformedOrMissingPlanSections() {
        assertNull(GeometryDashInputPlan.parsePlan(
                "LEVEL 1\ninput=wrong\n", 1, 0f, 100f));
        assertNull(GeometryDashInputPlan.parsePlan(
                "LEVEL 2\ninput=1,1\ninput=2,0\n", 1, 0f, 100f));
    }
}
