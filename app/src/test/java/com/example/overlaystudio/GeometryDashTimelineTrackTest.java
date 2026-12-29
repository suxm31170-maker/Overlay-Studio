package com.example.overlaystudio;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class GeometryDashTimelineTrackTest {
    @Test
    public void cueMovesAtTheSameRateEverySecond() {
        float start = GeometryDashTimelineTrack.cueScreenX(
                5000L, 0L, 100f, 300f, 4500L);
        float afterOneSecond = GeometryDashTimelineTrack.cueScreenX(
                5000L, 1000L, 100f, 300f, 4500L);
        float afterTwoSeconds = GeometryDashTimelineTrack.cueScreenX(
                5000L, 2000L, 100f, 300f, 4500L);
        assertEquals(300f / 4.5f, start - afterOneSecond, 0.001f);
        assertEquals(start - afterOneSecond,
                afterOneSecond - afterTwoSeconds, 0.001f);
    }

    @Test
    public void cueReachesFixedHitMarkerAtItsScheduledTime() {
        assertEquals(100f, GeometryDashTimelineTrack.cueScreenX(
                2500L, 2500L, 100f, 300f, 4500L), 0.001f);
    }

    @Test
    public void holdWidthRepresentsItsExactScheduledDuration() {
        assertEquals(40f, GeometryDashTimelineTrack.cueScreenWidth(
                1000L, 1600L, 300f, 4500L), 0.001f);
    }

    @Test
    public void rejectsInvalidTimelineInputs() {
        assertTrue(Float.isNaN(GeometryDashTimelineTrack.cueScreenX(
                100L, 0L, 100f, 0f, 4500L)));
        assertTrue(Float.isNaN(GeometryDashTimelineTrack.cueScreenWidth(
                200L, 100L, 300f, 4500L)));
    }
}
