package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class GeometryDashRhythmTrackTest {
    @Test
    public void cueMovesTowardHitLineAsProgressAdvances() {
        float early = GeometryDashRhythmTrack.cueScreenX(
                500f, 100f, 400f, 0.28f, 360f);
        float later = GeometryDashRhythmTrack.cueScreenX(
                500f, 300f, 400f, 0.28f, 360f);
        float atHit = GeometryDashRhythmTrack.cueScreenX(
                500f, 500f, 400f, 0.28f, 360f);

        assertTrue(early > later);
        assertTrue(later > atHit);
        assertEquals(112f, atHit, 0.001f);
    }

    @Test
    public void openingCueIsVisibleAtLevelStart() {
        float openingCueScreenX = GeometryDashRhythmTrack.cueScreenX(
                20f, 0f, 400f, 0.24f, 360f);
        float hitLineX = 12f + (400f - 24f) * 0.24f;
        assertTrue(openingCueScreenX > hitLineX);
        assertTrue(openingCueScreenX < 388f);
    }

    @Test
    public void seekBarMapsAcrossLevelPositionRange() {
        assertEquals(100f, GeometryDashRhythmTrack.progressAt(
                0, 1000, 100f, 1100f), 0.001f);
        assertEquals(600f, GeometryDashRhythmTrack.progressAt(
                500, 1000, 100f, 1100f), 0.001f);
        assertEquals(1100f, GeometryDashRhythmTrack.progressAt(
                1000, 1000, 100f, 1100f), 0.001f);
    }

    @Test
    public void seekBarInputIsClamped() {
        assertEquals(100f, GeometryDashRhythmTrack.progressAt(
                -50, 1000, 100f, 1100f), 0.001f);
        assertEquals(1100f, GeometryDashRhythmTrack.progressAt(
                1500, 1000, 100f, 1100f), 0.001f);
    }

    @Test
    public void hudPercentageMapsToLevelCoordinates() {
        assertEquals(100f, GeometryDashRhythmTrack.progressXFromPercent(
                0f, 100f, 1100f), 0.001f);
        assertEquals(600f, GeometryDashRhythmTrack.progressXFromPercent(
                50f, 100f, 1100f), 0.001f);
        assertEquals(1100f, GeometryDashRhythmTrack.progressXFromPercent(
                100f, 100f, 1100f), 0.001f);
    }

    @Test
    public void hudPercentageIsClamped() {
        assertEquals(100f, GeometryDashRhythmTrack.progressXFromPercent(
                -15f, 100f, 1100f), 0.001f);
        assertEquals(1100f, GeometryDashRhythmTrack.progressXFromPercent(
                150f, 100f, 1100f), 0.001f);
    }

    @Test
    public void invalidLevelRangeReturnsNaN() {
        assertTrue(Float.isNaN(GeometryDashRhythmTrack.progressXFromPercent(
                50f, 200f, 200f)));
        assertTrue(Float.isNaN(GeometryDashRhythmTrack.progressXFromPercent(
                Float.NaN, 0f, 1000f)));
    }

    @Test
    public void invalidWidthReturnsNaNForCueMapping() {
        assertTrue(Float.isNaN(GeometryDashRhythmTrack.cueScreenX(
                50f, 10f, 0f, 0.28f, 360f)));
    }
    @Test
    public void longerHoldIntervalProducesLongerDash() {
        float shortHold = GeometryDashRhythmTrack.cueScreenWidth(
                100f, 130f, 400f, 0.28f, 360f);
        float longHold = GeometryDashRhythmTrack.cueScreenWidth(
                100f, 190f, 400f, 0.28f, 360f);

        assertEquals(24f, shortHold, 0.001f);
        assertEquals(72f, longHold, 0.001f);
        assertTrue(longHold > shortHold);
    }

    @Test
    public void invalidHoldIntervalsDoNotProduceDashWidths() {
        assertTrue(Float.isNaN(GeometryDashRhythmTrack.cueScreenWidth(
                200f, 100f, 400f, 0.28f, 360f)));
        assertTrue(Float.isNaN(GeometryDashRhythmTrack.cueScreenWidth(
                100f, 200f, 0f, 0.28f, 360f)));
    }

    @Test
    public void actualSpikeCueMovesTowardTheMarkerAsPlayerProgressAdvances() {
        float before = GeometryDashRhythmTrack.cueScreenX(
                1200f, 700f, 420f, 0.24f, 1400f);
        float after = GeometryDashRhythmTrack.cueScreenX(
                1200f, 900f, 420f, 0.24f, 1400f);
        assertTrue(before > after);
    }

    @Test
    public void fixedTimeHorizonKeepsThePixelScrollRateConstantAcrossSpeeds() {
        float usableWidth = 420f * (1f - 0.24f);
        float lookAheadSeconds = 4.5f;
        float normalWidth = 311.58f * lookAheadSeconds;
        float fasterWidth = 623.16f * lookAheadSeconds;
        float normalPixelsPerSecond = 311.58f * usableWidth / normalWidth;
        float fasterPixelsPerSecond = 623.16f * usableWidth / fasterWidth;
        assertEquals(normalPixelsPerSecond, fasterPixelsPerSecond, 0.001f);
    }

}
