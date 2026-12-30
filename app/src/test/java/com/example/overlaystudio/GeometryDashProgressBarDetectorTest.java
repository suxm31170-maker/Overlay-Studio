package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeometryDashProgressBarDetectorTest {
    private int[] screenWithProgress(int width, int height, int percent) {
        int[] pixels = new int[width * height];
        java.util.Arrays.fill(pixels, 0xFF202020);
        int start = Math.round(width * 0.20f);
        int fullWidth = Math.round(width * 0.60f);
        int end = start + Math.round(fullWidth * percent / 100f);
        int top = Math.round(height * 0.08f);
        for (int y = top; y < top + 3; y++) {
            for (int x = start; x < end; x++) {
                pixels[y * width + x] = 0xFF35C8F0;
            }
        }
        return pixels;
    }

    @Test
    public void detectsHalfFilledProgressBar() {
        int width = 320;
        int height = 180;
        GeometryDashProgressBarDetector.Result result =
                GeometryDashProgressBarDetector.detect(
                        screenWithProgress(width, height, 50), width, height);

        assertTrue(result.found);
        assertEquals(50f, result.progressPercent, 2f);
    }

    @Test
    public void detectsSmallNonIntegerHudProgress() {
        int width = 320;
        int height = 180;
        GeometryDashProgressBarDetector.Result result =
                GeometryDashProgressBarDetector.detect(
                        screenWithProgress(width, height, 7), width, height);

        assertTrue(result.found);
        assertTrue(result.confidence >= 0.55f);
        assertEquals(7f, result.progressPercent, 2f);
    }

    @Test
    public void detectsTheFirstPercentOfHudProgress() {
        int width = 320;
        int height = 180;
        GeometryDashProgressBarDetector.Result result =
                GeometryDashProgressBarDetector.detect(
                        screenWithProgress(width, height, 1), width, height);

        assertTrue(result.found);
        assertEquals(1f, result.progressPercent, 0.6f);
    }

    @Test
    public void ignoresAProgressLikeLineBelowTheHudBand() {
        int width = 320;
        int height = 180;
        int[] pixels = new int[width * height];
        java.util.Arrays.fill(pixels, 0xFF202020);
        int start = Math.round(width * 0.20f);
        for (int y = Math.round(height * 0.30f); y < Math.round(height * 0.30f) + 3; y++) {
            for (int x = start; x < start + 80; x++) {
                pixels[y * width + x] = 0xFF35C8F0;
            }
        }

        GeometryDashProgressBarDetector.Result result =
                GeometryDashProgressBarDetector.detect(pixels, width, height);
        assertFalse(result.found);
    }

    @Test
    public void detectsCompletedProgressBar() {
        int width = 320;
        int height = 180;
        GeometryDashProgressBarDetector.Result result =
                GeometryDashProgressBarDetector.detect(
                        screenWithProgress(width, height, 100), width, height);

        assertTrue(result.found);
        assertEquals(100f, result.progressPercent, 1f);
    }

    @Test
    public void blankHudDoesNotInventProgress() {
        int width = 320;
        int height = 180;
        int[] pixels = new int[width * height];
        java.util.Arrays.fill(pixels, 0xFF202020);

        GeometryDashProgressBarDetector.Result result =
                GeometryDashProgressBarDetector.detect(pixels, width, height);

        assertFalse(result.found);
    }

    @Test
    public void rejectsIncorrectPixelDimensions() {
        try {
            GeometryDashProgressBarDetector.detect(new int[10], 320, 180);
            throw new AssertionError("Invalid dimensions should be rejected.");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("dimensions"));
        }
    }
}
