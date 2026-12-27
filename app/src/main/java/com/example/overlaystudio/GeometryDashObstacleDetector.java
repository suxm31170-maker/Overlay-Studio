package com.example.overlaystudio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Lightweight, on-device Geometry Dash shape detector.
 *
 * This is a heuristic detector, not a trained object-recognition model.
 * It looks for closed high-contrast triangular, circular and rectangular
 * contours. Decorative artwork can still produce false positives.
 */
public final class GeometryDashObstacleDetector {
    private GeometryDashObstacleDetector() { }

    private static final int MIN_COMPONENT_PIXELS = 14;
    private static final int MAX_COMPONENT_WIDTH = 54;
    private static final int MAX_COMPONENT_HEIGHT = 54;

    public static final class Detection {
        public final String type;
        public final int left;
        public final int top;
        public final int width;
        public final int height;
        public final double confidence;

        Detection(String type, int left, int top, int width, int height,
                  double confidence) {
            this.type = type;
            this.left = left;
            this.top = top;
            this.width = width;
            this.height = height;
            this.confidence = confidence;
        }

        public int distancePercent(int frameWidth) {
            if (frameWidth <= 0) return 0;
            return Math.max(0, Math.min(100, Math.round(left * 100f / frameWidth)));
        }
    }

    public static final class Result {
        public final boolean landscape;
        public final int width;
        public final int height;
        public final List<Detection> detections;
        public final int edgeThreshold;

        Result(boolean landscape, int width, int height,
               List<Detection> detections, int edgeThreshold) {
            this.landscape = landscape;
            this.width = width;
            this.height = height;
            this.detections = Collections.unmodifiableList(detections);
            this.edgeThreshold = edgeThreshold;
        }
    }

    public static Result detect(int[] pixels, int width, int height) {
        if (pixels == null) throw new IllegalArgumentException("Pixel sample is missing.");
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Sample dimensions must be positive.");
        }
        if ((long) width * height != pixels.length) {
            throw new IllegalArgumentException("Pixel count does not match sample dimensions.");
        }

        if (width < height || width < 64 || height < 48) {
            return new Result(false, width, height, new ArrayList<>(), 0);
        }

        int count = pixels.length;
        int[] strengths = new int[count];
        int[] histogram = new int[512];
        long strengthTotal = 0L;
        int strengthCount = 0;

        // A channel-wise Sobel edge strength also catches differently coloured
        // objects whose luminance happens to be similar to the background.
        for (int y = 1; y < height - 1; y++) {
            for (int x = 1; x < width - 1; x++) {
                int i = y * width + x;
                int p00 = pixels[i - width - 1];
                int p01 = pixels[i - width];
                int p02 = pixels[i - width + 1];
                int p10 = pixels[i - 1];
                int p12 = pixels[i + 1];
                int p20 = pixels[i + width - 1];
                int p21 = pixels[i + width];
                int p22 = pixels[i + width + 1];

                int red = channelGradient(p00, p01, p02, p10, p12, p20, p21, p22, 16);
                int green = channelGradient(p00, p01, p02, p10, p12, p20, p21, p22, 8);
                int blue = channelGradient(p00, p01, p02, p10, p12, p20, p21, p22, 0);
                int strength = Math.min(511, Math.max(red, Math.max(green, blue)));

                strengths[i] = strength;
                histogram[strength]++;
                strengthTotal += strength;
                strengthCount++;
            }
        }

        if (strengthCount == 0) {
            return new Result(true, width, height, new ArrayList<>(), 0);
        }

        int percentile = percentile(histogram, strengthCount, 0.88);
        int threshold = Math.max(34, Math.min(145, (int) Math.round(percentile * 0.62)));

        boolean[] edge = new boolean[count];
        for (int i = 0; i < count; i++) {
            edge[i] = strengths[i] >= threshold;
        }

        int[] labels = new int[count];
        int[] queue = new int[count];
        int nextLabel = 1;
        List<Detection> found = new ArrayList<>();

        for (int y = 1; y < height - 1; y++) {
            for (int x = 1; x < width - 1; x++) {
                int start = y * width + x;
                if (!edge[start] || labels[start] != 0) continue;

                int head = 0;
                int tail = 0;
                queue[tail++] = start;
                labels[start] = nextLabel;

                int minX = x;
                int maxX = x;
                int minY = y;
                int maxY = y;
                int componentPixels = 0;

                while (head < tail) {
                    int current = queue[head++];
                    int cx = current % width;
                    int cy = current / width;
                    componentPixels++;

                    minX = Math.min(minX, cx);
                    maxX = Math.max(maxX, cx);
                    minY = Math.min(minY, cy);
                    maxY = Math.max(maxY, cy);

                    for (int dy = -1; dy <= 1; dy++) {
                        int ny = cy + dy;
                        if (ny <= 0 || ny >= height - 1) continue;
                        for (int dx = -1; dx <= 1; dx++) {
                            if (dx == 0 && dy == 0) continue;
                            int nx = cx + dx;
                            if (nx <= 0 || nx >= width - 1) continue;
                            int neighbor = ny * width + nx;
                            if (edge[neighbor] && labels[neighbor] == 0) {
                                labels[neighbor] = nextLabel;
                                queue[tail++] = neighbor;
                            }
                        }
                    }
                }

                int boxWidth = maxX - minX + 1;
                int boxHeight = maxY - minY + 1;
                if (componentPixels >= MIN_COMPONENT_PIXELS
                        && boxWidth >= 6
                        && boxHeight >= 6
                        && boxWidth <= MAX_COMPONENT_WIDTH
                        && boxHeight <= MAX_COMPONENT_HEIGHT
                        && minX > width * 0.20f
                        && maxX < width - 3
                        && minY > height * 0.08f
                        && maxY < height - 3) {
                    Detection candidate = classifyComponent(
                            labels, width, height, nextLabel,
                            minX, minY, maxX, maxY);
                    if (candidate != null) found.add(candidate);
                }

                nextLabel++;
            }
        }

        suppressDuplicates(found);
        Collections.sort(found, Comparator.comparingInt(item -> item.left));
        if (found.size() > 8) {
            found = new ArrayList<>(found.subList(0, 8));
        }

        return new Result(true, width, height, found, threshold);
    }

    private static int channelGradient(
            int p00, int p01, int p02,
            int p10, int p12,
            int p20, int p21, int p22,
            int shift) {
        int a = (p00 >> shift) & 0xFF;
        int b = (p01 >> shift) & 0xFF;
        int c = (p02 >> shift) & 0xFF;
        int d = (p10 >> shift) & 0xFF;
        int e = (p12 >> shift) & 0xFF;
        int f = (p20 >> shift) & 0xFF;
        int g = (p21 >> shift) & 0xFF;
        int h = (p22 >> shift) & 0xFF;

        int gx = -a - 2 * d - f + c + 2 * e + h;
        int gy = -a - 2 * b - c + f + 2 * g + h;
        return (Math.abs(gx) + Math.abs(gy)) / 4;
    }

    private static int percentile(int[] histogram, int count, double fraction) {
        int target = Math.max(1, (int) Math.ceil(count * fraction));
        int accumulated = 0;
        for (int value = 0; value < histogram.length; value++) {
            accumulated += histogram[value];
            if (accumulated >= target) return value;
        }
        return histogram.length - 1;
    }

    private static Detection classifyComponent(
            int[] labels, int frameWidth, int frameHeight, int label,
            int left, int top, int right, int bottom) {
        int boxWidth = right - left + 1;
        int boxHeight = bottom - top + 1;
        double ratio = boxWidth / (double) boxHeight;

        double triangleScore = 0.0;
        if (ratio >= 0.42 && ratio <= 2.2) {
            triangleScore = Math.max(
                    triangleCoverage(labels, frameWidth, frameHeight, label,
                            left, top, right, bottom, false),
                    triangleCoverage(labels, frameWidth, frameHeight, label,
                            left, top, right, bottom, true));
        }

        double circleScore = 0.0;
        if (ratio >= 0.68 && ratio <= 1.42) {
            circleScore = circleCoverage(labels, frameWidth, frameHeight, label,
                    left, top, right, bottom);
        }

        double rectangleScore = 0.0;
        if (ratio >= 0.48 && ratio <= 2.5) {
            rectangleScore = rectangleCoverage(labels, frameWidth, frameHeight, label,
                    left, top, right, bottom);
        }

        if (triangleScore >= 0.57
                && triangleScore >= circleScore
                && triangleScore >= rectangleScore - 0.04) {
            return new Detection("SPIKE", left, top, boxWidth, boxHeight, triangleScore);
        }

        // A square's diagonal sample points can resemble a circle when the
        // edge search tolerance is wide. Prefer a strong four-sided contour.
        if (rectangleScore >= 0.82
                && rectangleScore >= circleScore - 0.02
                && rectangleScore > triangleScore) {
            return new Detection("BLOCK", left, top, boxWidth, boxHeight, rectangleScore);
        }

        // Circular hazards should follow the round perimeter substantially
        // better than they follow the four straight sides of a rectangle.
        if (circleScore >= 0.62
                && circleScore > rectangleScore + 0.08
                && circleScore > triangleScore) {
            return new Detection("SAW", left, top, boxWidth, boxHeight, circleScore);
        }

        if (rectangleScore >= 0.68
                && rectangleScore > triangleScore
                && rectangleScore > circleScore) {
            return new Detection("BLOCK", left, top, boxWidth, boxHeight, rectangleScore);
        }

        return null;
    }

    private static double triangleCoverage(
            int[] labels, int width, int height, int label,
            int left, int top, int right, int bottom, boolean inverted) {
        int hit = 0;
        int total = 0;
        int edgeSamples = 24;

        for (int i = 0; i < edgeSamples; i++) {
            double t = i / (double) (edgeSamples - 1);
            double y = inverted
                    ? top + t * (bottom - top)
                    : top + t * (bottom - top);
            double leftX;
            double rightX;

            if (inverted) {
                leftX = left + t * (right - left) / 2.0;
                rightX = right - t * (right - left) / 2.0;
            } else {
                leftX = left + (1.0 - t) * (right - left) / 2.0;
                rightX = right - (1.0 - t) * (right - left) / 2.0;
            }

            if (nearLabel(labels, width, height, label, leftX, y, 2)) hit++;
            if (nearLabel(labels, width, height, label, rightX, y, 2)) hit++;
            total += 2;
        }

        int baseSamples = 16;
        double baseY = inverted ? top : bottom;
        for (int i = 0; i < baseSamples; i++) {
            double x = left + i * (right - left) / (double) (baseSamples - 1);
            if (nearLabel(labels, width, height, label, x, baseY, 2)) hit++;
            total++;
        }
        return hit / (double) total;
    }

    private static double circleCoverage(
            int[] labels, int width, int height, int label,
            int left, int top, int right, int bottom) {
        double centerX = (left + right) / 2.0;
        double centerY = (top + bottom) / 2.0;
        double radiusX = Math.max(1.0, (right - left) / 2.0);
        double radiusY = Math.max(1.0, (bottom - top) / 2.0);
        int hits = 0;
        int samples = 48;

        for (int i = 0; i < samples; i++) {
            double angle = i * Math.PI * 2.0 / samples;
            double x = centerX + Math.cos(angle) * radiusX;
            double y = centerY + Math.sin(angle) * radiusY;
            if (nearLabel(labels, width, height, label, x, y, 2)) hits++;
        }
        return hits / (double) samples;
    }

    private static double rectangleCoverage(
            int[] labels, int width, int height, int label,
            int left, int top, int right, int bottom) {
        int hits = 0;
        int total = 0;
        int samples = 12;

        for (int i = 0; i < samples; i++) {
            double t = i / (double) (samples - 1);
            double x = left + t * (right - left);
            double y = top + t * (bottom - top);
            if (nearLabel(labels, width, height, label, x, top, 2)) hits++;
            if (nearLabel(labels, width, height, label, x, bottom, 2)) hits++;
            if (nearLabel(labels, width, height, label, left, y, 2)) hits++;
            if (nearLabel(labels, width, height, label, right, y, 2)) hits++;
            total += 4;
        }
        return hits / (double) total;
    }

    private static boolean nearLabel(
            int[] labels, int width, int height, int label,
            double pointX, double pointY, int radius) {
        int x = (int) Math.round(pointX);
        int y = (int) Math.round(pointY);
        for (int dy = -radius; dy <= radius; dy++) {
            int ny = y + dy;
            if (ny < 0 || ny >= height) continue;
            for (int dx = -radius; dx <= radius; dx++) {
                int nx = x + dx;
                if (nx < 0 || nx >= width) continue;
                if (labels[ny * width + nx] == label) return true;
            }
        }
        return false;
    }

    private static void suppressDuplicates(List<Detection> detections) {
        Collections.sort(detections,
                (a, b) -> Double.compare(b.confidence, a.confidence));
        List<Detection> accepted = new ArrayList<>();

        for (Detection candidate : detections) {
            boolean duplicate = false;
            for (Detection existing : accepted) {
                if (intersectionOverUnion(candidate, existing) >= 0.35) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) accepted.add(candidate);
        }

        detections.clear();
        detections.addAll(accepted);
    }

    private static double intersectionOverUnion(Detection a, Detection b) {
        int left = Math.max(a.left, b.left);
        int top = Math.max(a.top, b.top);
        int right = Math.min(a.left + a.width, b.left + b.width);
        int bottom = Math.min(a.top + a.height, b.top + b.height);
        int intersection = Math.max(0, right - left) * Math.max(0, bottom - top);
        int union = a.width * a.height + b.width * b.height - intersection;
        return union <= 0 ? 0.0 : intersection / (double) union;
    }

    public static String formatSummary(Result result) {
        if (result == null) return "Geometry Dash: waiting for scan";
        if (!result.landscape) return "Geometry Dash: rotate to landscape";
        if (result.detections.isEmpty()) {
            return "Geometry Dash: scanning • no clear shapes yet";
        }

        StringBuilder text = new StringBuilder("Possible: ");
        int shown = Math.min(3, result.detections.size());
        for (int i = 0; i < shown; i++) {
            Detection item = result.detections.get(i);
            if (i > 0) text.append(" • ");
            text.append(item.type)
                    .append(' ')
                    .append(item.distancePercent(result.width))
                    .append('%');
        }
        if (result.detections.size() > shown) {
            text.append(" • +").append(result.detections.size() - shown);
        }
        return text.toString();
    }
}
