package com.example.overlaystudio;

/**
 * Experimental Geometry Dash classic-mode progress-bar detector.
 *
 * It looks for the bright/coloured filled segment in the upper HUD band.
 * This is a visual estimate, not game-state access. Real-device calibration
 * is still required because HUD scale and colours can vary.
 */
public final class GeometryDashProgressBarDetector {
    private static final float TOP_SEARCH_RATIO = 0.20f;
    private static final float EXPECTED_START_RATIO = 0.20f;
    private static final float EXPECTED_BAR_WIDTH_RATIO = 0.60f;
    private static final float MIN_RUN_WIDTH_RATIO = 0.025f;
    private static final int MAX_GAP = 2;

    public static final class Result {
        public final boolean found;
        public final float progressPercent;
        public final float confidence;
        public final int row;
        public final int startX;
        public final int endX;

        Result(boolean found, float progressPercent, float confidence,
               int row, int startX, int endX) {
            this.found = found;
            this.progressPercent = progressPercent;
            this.confidence = confidence;
            this.row = row;
            this.startX = startX;
            this.endX = endX;
        }
    }

    private static final class Run {
        final int row;
        final int start;
        final int end;
        final int support;

        Run(int row, int start, int end, int support) {
            this.row = row;
            this.start = start;
            this.end = end;
            this.support = support;
        }

        int length() {
            return end - start + 1;
        }
    }

    private GeometryDashProgressBarDetector() { }

    public static Result detect(int[] pixels, int width, int height) {
        if (pixels == null) throw new IllegalArgumentException("Pixel sample is missing.");
        if (width < 40 || height < 20 || (long) width * height != pixels.length) {
            throw new IllegalArgumentException("Pixel sample dimensions are invalid.");
        }

        int minX = Math.round(width * 0.12f);
        int maxX = Math.round(width * 0.88f);
        int maxY = Math.max(2, Math.round(height * TOP_SEARCH_RATIO));
        Run best = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (int y = 1; y < maxY; y++) {
            int start = -1;
            int lastActive = -1;
            int gaps = 0;

            for (int x = minX; x <= maxX; x++) {
                boolean active = x < maxX && isHudFill(pixels[y * width + x]);
                if (active) {
                    if (start < 0) start = x;
                    lastActive = x;
                    gaps = 0;
                } else if (start >= 0) {
                    gaps++;
                    if (gaps > MAX_GAP || x == maxX) {
                        int length = lastActive - start + 1;
                        if (isPlausibleRun(width, start, length)) {
                            int support = countVerticalSupport(
                                    pixels, width, height, start, lastActive, y, maxY);
                            double startPenalty = Math.abs(
                                    start - width * EXPECTED_START_RATIO) / (double) width;
                            double score = length + support * 5.0 - startPenalty * width * 0.35;
                            if (score > bestScore) {
                                bestScore = score;
                                best = new Run(y, start, lastActive, support);
                            }
                        }
                        start = -1;
                        lastActive = -1;
                        gaps = 0;
                    }
                }
            }
        }

        if (best == null) return new Result(false, -1f, 0f, -1, -1, -1);

        float expectedWidth = width * EXPECTED_BAR_WIDTH_RATIO;
        float rawProgress = best.length() / expectedWidth * 100f;
        float progress = clamp(rawProgress, 0f, 100f);
        float startError = Math.abs(best.start - width * EXPECTED_START_RATIO)
                / Math.max(1f, width * EXPECTED_START_RATIO);
        float supportScore = Math.min(1f, best.support / 4f);
        float lengthScore = Math.min(1f, best.length() / Math.max(1f, expectedWidth));
        float confidence = clamp(
                0.25f + supportScore * 0.45f + lengthScore * 0.20f
                        + (1f - Math.min(1f, startError)) * 0.10f,
                0f, 1f);

        // Do not report a percentage from isolated text or a tiny bright speck.
        boolean found = best.support >= 1 && best.length() >= width * MIN_RUN_WIDTH_RATIO
                && startError <= 0.18f && confidence >= 0.35f;
        return new Result(found, found ? progress : -1f, confidence,
                best.row, best.start, best.end);
    }

    private static boolean isPlausibleRun(int width, int start, int length) {
        float startRatio = start / (float) width;
        float lengthRatio = length / (float) width;
        return startRatio >= 0.13f && startRatio <= 0.34f
                && lengthRatio >= MIN_RUN_WIDTH_RATIO && lengthRatio <= 0.68f;
    }

    private static int countVerticalSupport(int[] pixels, int width, int height,
                                            int start, int end, int row, int maxY) {
        int support = 0;
        int expectedLength = end - start + 1;
        for (int y = Math.max(0, row - 2); y <= Math.min(maxY - 1, row + 2); y++) {
            if (y == row) continue;
            int active = 0;
            for (int x = start; x <= end; x += 2) {
                if (isHudFill(pixels[y * width + x])) active++;
            }
            int samples = Math.max(1, (expectedLength + 1) / 2);
            if (active >= Math.ceil(samples * 0.70)) support++;
        }
        return support;
    }

    private static boolean isHudFill(int color) {
        int red = (color >> 16) & 0xFF;
        int green = (color >> 8) & 0xFF;
        int blue = color & 0xFF;
        int max = Math.max(red, Math.max(green, blue));
        int min = Math.min(red, Math.min(green, blue));
        int luminance = (int) (0.2126 * red + 0.7152 * green + 0.0722 * blue);
        int saturation = max - min;
        return luminance >= 205 || (saturation >= 45 && luminance >= 80);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
