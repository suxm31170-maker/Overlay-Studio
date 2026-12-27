package com.example.overlaystudio;

public final class ScreenFrameAnalyzer {
    private ScreenFrameAnalyzer() { }

    public static final class Metrics {
        public final int width;
        public final int height;
        public final double averageLuminance;
        public final double contrast;
        public final double edgeActivity;

        Metrics(int width, int height, double averageLuminance,
                double contrast, double edgeActivity) {
            this.width = width;
            this.height = height;
            this.averageLuminance = averageLuminance;
            this.contrast = contrast;
            this.edgeActivity = edgeActivity;
        }
    }

    public static Metrics analyze(int[] pixels, int width, int height) {
        if (pixels == null) throw new IllegalArgumentException("Pixel sample is missing.");
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Sample dimensions must be positive.");
        }
        if ((long) width * height != pixels.length) {
            throw new IllegalArgumentException("Pixel count does not match sample dimensions.");
        }

        int count = pixels.length;
        double sum = 0.0;
        double squareSum = 0.0;
        double[] luminance = new double[count];

        for (int i = 0; i < count; i++) {
            int color = pixels[i];
            double value = 0.2126 * ((color >> 16) & 0xFF)
                    + 0.7152 * ((color >> 8) & 0xFF)
                    + 0.0722 * (color & 0xFF);
            luminance[i] = value;
            sum += value;
            squareSum += value * value;
        }

        double mean = sum / count;
        double variance = Math.max(0.0, squareSum / count - mean * mean);
        double edgeSum = 0.0;
        int edgeCount = 0;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                if (x + 1 < width) {
                    edgeSum += Math.abs(luminance[index] - luminance[index + 1]);
                    edgeCount++;
                }
                if (y + 1 < height) {
                    edgeSum += Math.abs(luminance[index] - luminance[index + width]);
                    edgeCount++;
                }
            }
        }

        double edgeActivity = edgeCount == 0 ? 0.0 : edgeSum / edgeCount;
        return new Metrics(width, height, mean, Math.sqrt(variance), edgeActivity);
    }
}
