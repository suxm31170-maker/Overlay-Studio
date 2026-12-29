package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class GeometryDashPercentageReaderTest {
    @Test
    public void readsDisplayedPercentage() {
        assertEquals(42, GeometryDashPercentageReader.parsePercent("42%"));
        assertEquals(7, GeometryDashPercentageReader.parsePercent("Level 7 %"));
        assertEquals(100, GeometryDashPercentageReader.parsePercent("100%"));
        assertEquals(0, GeometryDashPercentageReader.parsePercent("0%"));
    }

    @Test
    public void findsPercentInsideMultilineOcrOutput() {
        assertEquals(86, GeometryDashPercentageReader.parsePercent("Geometry Dash\n86 %\nPause"));
    }

    @Test
    public void rejectsBareNumbersAndOutOfRangePercentages() {
        assertEquals(-1, GeometryDashPercentageReader.parsePercent("86"));
        assertEquals(-1, GeometryDashPercentageReader.parsePercent("101%"));
        assertEquals(-1, GeometryDashPercentageReader.parsePercent("-4%"));
        assertEquals(-1, GeometryDashPercentageReader.parsePercent("progress"));
    }

    @Test
    public void skipsInvalidTokenAndFindsNextValidOne() {
        assertEquals(73, GeometryDashPercentageReader.parsePercent("101% 73%"));
    }

    @Test
    public void ignoresOverlayHudStatusButKeepsGamePercentage() {
        assertEquals(-1, GeometryDashPercentageReader.parsePercent("HUD 48% text"));
        assertEquals(47, GeometryDashPercentageReader.parsePercent(
                "47%\nHUD 48% text"));
    }

    @Test
    public void ignoresFloatingRhythmBarEstimate() {
        assertEquals(-1, GeometryDashPercentageReader.parsePercent(
                "LIVE • estimated 48% • X 1234"));
        assertEquals(47, GeometryDashPercentageReader.parsePercent(
                "47%\nLIVE • estimated 48% • X 1234"));
    }

    @Test
    public void acceptsBareNumberOnlyInDedicatedHudCrop() {
        assertEquals(42, GeometryDashPercentageReader.parseHudPercent("42"));
        assertEquals(7, GeometryDashPercentageReader.parseHudPercent("Level 7 %"));
        assertEquals(-1, GeometryDashPercentageReader.parseHudPercent("Level 7"));
        assertEquals(-1, GeometryDashPercentageReader.parseHudPercent("101"));
    }

    @Test
    public void acceptsBareHudNumberOnItsOwnLineWhenPercentGlyphIsMissing() {
        assertEquals(42, GeometryDashPercentageReader.parseHudPercent(
                "Geometry Dash\\n42\\nPause"));
        assertEquals(0, GeometryDashPercentageReader.parseHudPercent(
                "0\\nPaused"));
    }

    @Test
    public void handlesNullAndEmptyInput() {
        assertEquals(-1, GeometryDashPercentageReader.parsePercent(null));
        assertEquals(-1, GeometryDashPercentageReader.parsePercent(""));
    }
}
