package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class GeometryDashPlaybackClockTest {
    @Test
    public void playDetectionCompensatesForTwoFrameStartDelay() {
        assertEquals(1820L, GeometryDashPlaybackClock.startAt(2000L));
    }

    @Test
    public void elapsedTimeAdvancesWithTheMonotonicClock() {
        assertEquals(250L, GeometryDashPlaybackClock.elapsedMs(2250L, 2000L));
    }

    @Test
    public void elapsedTimeDoesNotBecomeNegativeBeforePlayIsDetected() {
        assertEquals(0L, GeometryDashPlaybackClock.elapsedMs(1800L, 2000L));
        assertEquals(0L, GeometryDashPlaybackClock.elapsedMs(2000L, 0L));
    }

    @Test
    public void invalidDetectionTimestampDoesNotStartTheClock() {
        assertEquals(0L, GeometryDashPlaybackClock.startAt(0L));
    }
}
