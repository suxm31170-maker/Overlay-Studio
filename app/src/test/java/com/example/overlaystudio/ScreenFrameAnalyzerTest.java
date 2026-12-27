package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ScreenFrameAnalyzerTest {
    @Test
    public void blackScreenHasZeroBrightnessAndContrast() {
        ScreenFrameAnalyzer.Metrics result =
                ScreenFrameAnalyzer.analyze(new int[]{0xFF000000, 0xFF000000}, 2, 1);

        assertEquals(0.0, result.averageLuminance, 0.001);
        assertEquals(0.0, result.contrast, 0.001);
        assertEquals(0.0, result.edgeActivity, 0.001);
    }

    @Test
    public void whiteScreenHasMaximumBrightness() {
        ScreenFrameAnalyzer.Metrics result =
                ScreenFrameAnalyzer.analyze(new int[]{0xFFFFFFFF, 0xFFFFFFFF}, 2, 1);

        assertEquals(255.0, result.averageLuminance, 0.001);
        assertEquals(0.0, result.contrast, 0.001);
    }

    @Test
    public void highContrastPatternProducesEdgeActivity() {
        ScreenFrameAnalyzer.Metrics result =
                ScreenFrameAnalyzer.analyze(
                        new int[]{0xFF000000, 0xFFFFFFFF, 0xFF000000, 0xFFFFFFFF},
                        4, 1);

        assertTrue(result.contrast > 100.0);
        assertTrue(result.edgeActivity > 100.0);
    }

    @Test
    public void mismatchedSampleDimensionsAreRejected() {
        try {
            ScreenFrameAnalyzer.analyze(new int[]{0xFF000000}, 2, 2);
            fail("Invalid pixel dimensions should be rejected.");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Pixel count"));
        }
    }
}
