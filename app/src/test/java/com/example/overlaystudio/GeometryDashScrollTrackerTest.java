package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeometryDashScrollTrackerTest {
    private int[] pattern(int width, int height, int offset) {
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int sourceX = Math.floorMod(x + offset, width);
                int value = (sourceX * 37 + y * 19 + sourceX * y * 3
                        + sourceX * sourceX * 7) & 0xFF;
                value = 0xFF000000 | (value << 16) | (value << 8) | value;
                pixels[y * width + x] = value;
            }
        }
        return pixels;
    }

    @Test
    public void firstFrameOnlyInitializesTracker() {
        GeometryDashScrollTracker tracker = new GeometryDashScrollTracker();
        GeometryDashScrollTracker.Result result = tracker.observe(pattern(100, 60, 0), 100, 60);

        assertFalse(result.reliable);
        assertEquals(0, tracker.getAccumulatedShiftPixels());
    }

    @Test
    public void detectsHorizontalTranslationAcrossFrames() {
        GeometryDashScrollTracker tracker = new GeometryDashScrollTracker();
        tracker.observe(pattern(100, 60, 0), 100, 60);
        GeometryDashScrollTracker.Result result =
                tracker.observe(pattern(100, 60, 5), 100, 60);

        assertTrue(result.reliable);
        assertEquals(5, result.shiftPixels);
        assertEquals(5, tracker.getAccumulatedShiftPixels());
    }

    @Test
    public void staticFrameDoesNotInventMovement() {
        GeometryDashScrollTracker tracker = new GeometryDashScrollTracker();
        int[] still = pattern(100, 60, 0);
        tracker.observe(still, 100, 60);
        GeometryDashScrollTracker.Result result = tracker.observe(still, 100, 60);

        assertFalse(result.reliable);
        assertEquals(0, tracker.getAccumulatedShiftPixels());
    }

    @Test
    public void animatedOverlayBandAloneDoesNotCountAsGameMovement() {
        GeometryDashScrollTracker tracker = new GeometryDashScrollTracker();
        int width = 100;
        int height = 60;
        int[] first = pattern(width, height, 0);
        int[] changedOverlayOnly = first.clone();
        int[] shifted = pattern(width, height, 5);
        int overlayBandEnd = (height * 35) / 100;

        for (int y = 0; y < overlayBandEnd; y++) {
            System.arraycopy(shifted, y * width,
                    changedOverlayOnly, y * width, width);
        }

        tracker.observe(first, width, height);
        GeometryDashScrollTracker.Result result =
                tracker.observe(changedOverlayOnly, width, height);

        assertFalse(result.reliable);
        assertEquals(0, tracker.getAccumulatedShiftPixels());
    }

    @Test
    public void resetClearsAccumulatedMotion() {
        GeometryDashScrollTracker tracker = new GeometryDashScrollTracker();
        tracker.observe(pattern(100, 60, 0), 100, 60);
        tracker.observe(pattern(100, 60, 4), 100, 60);
        tracker.reset();

        assertEquals(0, tracker.getAccumulatedShiftPixels());
        assertFalse(tracker.observe(pattern(100, 60, 0), 100, 60).reliable);
    }
}
