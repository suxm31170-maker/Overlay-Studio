package com.example.overlaystudio;

import java.util.Locale;

/**
 * Tracks game modes that this cue guide can safely explain.
 * Cube mode is supported; other modes are deliberately manual until their
 * movement and input rules have their own tested guidance model.
 */
public final class GeometryDashCueModeTracker {
    private boolean cubeMode = true;
    private String manualModeLabel = "";

    public boolean observePortalAction(String action) {
        if (action == null) return false;
        String normalized = action.trim().toUpperCase(Locale.ROOT);

        if ("MODE_CUBE".equals(normalized)) {
            cubeMode = true;
            manualModeLabel = "";
            return true;
        }

        if ("MODE_CHANGE".equals(normalized) || normalized.startsWith("MODE_")) {
            cubeMode = false;
            if ("MODE_CHANGE".equals(normalized)) {
                manualModeLabel = "UNKNOWN MODE";
            } else {
                manualModeLabel = normalized.substring("MODE_".length()) + " MODE";
            }
            return true;
        }
        return false;
    }

    public boolean isCubeMode() {
        return cubeMode;
    }

    public String getManualModeLabel() {
        return manualModeLabel.isEmpty() ? "UNKNOWN MODE" : manualModeLabel;
    }
}
