package com.example.overlaystudio;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Extracts Geometry Dash's explicit percentage token from OCR output. */
public final class GeometryDashPercentageReader {
    private static final Pattern PERCENT_TOKEN =
            Pattern.compile("(?<![0-9.+-])([0-9]{1,3})\\s*%(?![0-9])");

    private GeometryDashPercentageReader() { }

    /**
     * Parses the tightly-cropped top-centre Geometry Dash HUD. Some OCR passes
     * omit the small percent glyph, so accept a line containing only a number
     * when it is unambiguous inside this dedicated HUD crop.
     */
    public static int parseHudPercent(String recognizedText) {
        int explicit = parsePercent(recognizedText);
        if (explicit >= 0 || recognizedText == null || recognizedText.isEmpty()) {
            return explicit;
        }
        String[] lines = recognizedText.split("\\\\R");
        for (String line : lines) {
            String candidate = line.trim();
            if (!candidate.matches("[0-9]{1,3}")) continue;
            try {
                int value = Integer.parseInt(candidate);
                if (value >= 0 && value <= 100) return value;
            } catch (NumberFormatException ignored) {
                // Continue looking for an unambiguous HUD number.
            }
        }
        return -1;
    }

    /**
     * Returns a percentage from 0 to 100, or -1 when OCR did not return
     * an unambiguous percent token. Bare numbers are deliberately rejected.
     */
    public static int parsePercent(String recognizedText) {
        if (recognizedText == null || recognizedText.isEmpty()) return -1;

        // Ignore the app's own overlay labels if they appear in the capture.
        // The floating rhythm bar can show an estimated percentage near the game HUD.
        String[] lines = recognizedText.split("\\R");
        for (String line : lines) {
            String upper = line.toUpperCase(java.util.Locale.ROOT);
            if (upper.contains("HUD") || upper.contains("LIVE")
                    || upper.contains("ESTIMATED") || upper.contains("OVERLAY")) {
                continue;
            }
            Matcher matcher = PERCENT_TOKEN.matcher(line);
            while (matcher.find()) {
                try {
                    int value = Integer.parseInt(matcher.group(1));
                    if (value >= 0 && value <= 100) return value;
                } catch (NumberFormatException ignored) {
                    // Continue looking for a valid token in the OCR output.
                }
            }
        }
        return -1;
    }
}
