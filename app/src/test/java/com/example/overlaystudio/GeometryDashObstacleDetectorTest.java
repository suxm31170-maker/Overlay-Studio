package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class GeometryDashObstacleDetectorTest {
    private static final int BACKGROUND = 0xFF202020;
    private static final int OBJECT = 0xFFF0F0F0;

    @Test
    public void detectsHighContrastSpike() {
        int width = 120;
        int height = 80;
        int[] pixels = blank(width, height);

        for (int y = 20; y <= 43; y++) {
            int halfWidth = y - 20;
            int center = 62;
            for (int x = center - halfWidth; x <= center + halfWidth; x++) {
                pixels[y * width + x] = OBJECT;
            }
        }

        GeometryDashObstacleDetector.Result result =
                GeometryDashObstacleDetector.detect(pixels, width, height);
        assertTrue("A triangle-shaped obstacle should be found.",
                containsType(result, "SPIKE"));
    }

    @Test
    public void detectsHighContrastBlock() {
        int width = 120;
        int height = 80;
        int[] pixels = blank(width, height);

        for (int y = 25; y <= 43; y++) {
            for (int x = 70; x <= 89; x++) {
                pixels[y * width + x] = OBJECT;
            }
        }

        GeometryDashObstacleDetector.Result result =
                GeometryDashObstacleDetector.detect(pixels, width, height);
        assertTrue("A rectangular obstacle should be found.",
                containsType(result, "BLOCK"));
    }

    @Test
    public void detectsCircularSawShape() {
        int width = 120;
        int height = 80;
        int[] pixels = blank(width, height);
        double centerX = 77.0;
        double centerY = 37.0;
        double radius = 11.0;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double distance = Math.hypot(x - centerX, y - centerY);
                if (Math.abs(distance - radius) <= 2.0) {
                    pixels[y * width + x] = OBJECT;
                }
            }
        }

        GeometryDashObstacleDetector.Result result =
                GeometryDashObstacleDetector.detect(pixels, width, height);
        assertTrue("A circular hazard should be found.",
                containsType(result, "SAW"));
    }

    @Test
    public void blankFrameDoesNotInventObstacles() {
        GeometryDashObstacleDetector.Result result =
                GeometryDashObstacleDetector.detect(blank(120, 80), 120, 80);
        assertTrue(result.detections.isEmpty());
    }

    @Test
    public void portraitFrameRequestsLandscape() {
        GeometryDashObstacleDetector.Result result =
                GeometryDashObstacleDetector.detect(blank(80, 120), 80, 120);
        assertFalse(result.landscape);
        assertEquals("Geometry Dash: rotate to landscape",
                GeometryDashObstacleDetector.formatSummary(result));
    }

    @Test
    public void mismatchedPixelCountIsRejected() {
        try {
            GeometryDashObstacleDetector.detect(new int[]{BACKGROUND}, 2, 2);
            fail("Mismatched dimensions should be rejected.");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Pixel count"));
        }
    }

    private int[] blank(int width, int height) {
        int[] pixels = new int[width * height];
        java.util.Arrays.fill(pixels, BACKGROUND);
        return pixels;
    }

    private boolean containsType(
            GeometryDashObstacleDetector.Result result, String type) {
        for (GeometryDashObstacleDetector.Detection detection : result.detections) {
            if (type.equals(detection.type)) return true;
        }
        return false;
    }
}
