package com.example.overlaystudio;

/**
 * Estimates horizontal camera movement from consecutive Geometry Dash screen samples.
 *
 * This is only a relative visual-motion signal. It is not an absolute level coordinate:
 * a later calibration step must map accumulated screen pixels to official level X units.
 */
public final class GeometryDashScrollTracker {
    private static final int MAX_SHIFT_PIXELS = 24;
    private static final int X_STEP = 2;
    private static final int Y_STEP = 3;
    private static final double MIN_CONFIDENCE = 0.015;

    private int[] previous;
    private int previousWidth;
    private int previousHeight;
    private int accumulatedShiftPixels;

    public static final class Result {
        public final int shiftPixels;
        public final double confidence;
        public final boolean reliable;

        Result(int shiftPixels, double confidence, boolean reliable) {
            this.shiftPixels = shiftPixels;
            this.confidence = confidence;
            this.reliable = reliable;
        }
    }

    public Result observe(int[] pixels, int width, int height) {
        if (pixels == null) throw new IllegalArgumentException("Pixel sample is missing.");
        if (width < 8 || height < 8 || (long) width * height != pixels.length) {
            throw new IllegalArgumentException("Pixel sample dimensions are invalid.");
        }

        if (previous == null || width != previousWidth || height != previousHeight) {
            previous = pixels.clone();
            previousWidth = width;
            previousHeight = height;
            accumulatedShiftPixels = 0;
            return new Result(0, 0.0, false);
        }

        double bestCost = Double.POSITIVE_INFINITY;
        double secondCost = Double.POSITIVE_INFINITY;
        int bestShift = 0;

        // The rhythm overlay is placed around 22%-31% of screen height.
        // Exclude that whole upper band so its animated dots cannot become
        // false "game movement" and keep the lane running while the game pauses.
        int minY = Math.max(1, (height * 35) / 100);
        int maxY = Math.max(minY + 1, height - Math.max(1, height / 10));
        int minX = MAX_SHIFT_PIXELS + 2;
        int maxX = width - MAX_SHIFT_PIXELS - 2;

        for (int shift = -MAX_SHIFT_PIXELS; shift <= MAX_SHIFT_PIXELS; shift++) {
            long difference = 0L;
            int samples = 0;
            for (int y = minY; y < maxY; y += Y_STEP) {
                int row = y * width;
                for (int x = minX; x < maxX; x += X_STEP) {
                    int currentLum = luminance(pixels[row + x]);
                    int previousLum = luminance(previous[row + x + shift]);
                    difference += Math.abs(currentLum - previousLum);
                    samples++;
                }
            }
            if (samples == 0) continue;
            double cost = difference / (double) samples;
            if (cost < bestCost) {
                secondCost = bestCost;
                bestCost = cost;
                bestShift = shift;
            } else if (cost < secondCost) {
                secondCost = cost;
            }
        }

        previous = pixels.clone();
        double confidence = Double.isFinite(secondCost)
                ? Math.max(0.0, (secondCost - bestCost) / Math.max(1.0, secondCost))
                : 0.0;
        boolean reliable = confidence >= MIN_CONFIDENCE && bestShift != 0;
        if (reliable) accumulatedShiftPixels += bestShift;
        return new Result(reliable ? bestShift : 0, confidence, reliable);
    }

    public int getAccumulatedShiftPixels() {
        return accumulatedShiftPixels;
    }

    public void reset() {
        previous = null;
        previousWidth = 0;
        previousHeight = 0;
        accumulatedShiftPixels = 0;
    }

    private static int luminance(int color) {
        return (int) (0.2126 * ((color >> 16) & 0xFF)
                + 0.7152 * ((color >> 8) & 0xFF)
                + 0.0722 * (color & 0xFF));
    }
}
