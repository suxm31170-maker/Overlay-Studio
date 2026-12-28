package com.example.overlaystudio;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Loads the bundled reference input schedule for an official classic level.
 *
 * The source schedules use Geometry Dash's 240 Hz physics tick. Tick positions
 * are mapped linearly onto the installed level's imported X bounds for this
 * first Android experiment. That mapping is approximate, not a verified
 * Android/Lite physics conversion.
 */
public final class GeometryDashInputPlan {
    private static final int FIRST_LEVEL = 1;
    private static final int LAST_LITE_LEVEL = 21;
    private static final int LEVELS_PER_ASSET = 3;
    private static final int TAP_MAX_HOLD_TICKS = 2;

    private GeometryDashInputPlan() { }

    private static final class InputTransition {
        final long tick;
        final int pressed;

        InputTransition(long tick, int pressed) {
            this.tick = tick;
            this.pressed = pressed;
        }
    }

    /**
     * Returns cue events for a Lite level, or null when the bundled plan is
     * missing or malformed so the caller can fall back to the object guide.
     */
    public static JSONArray loadEvents(Context context, int levelId,
                                       float minimumX, float maximumX) {
        if (context == null || levelId < FIRST_LEVEL || levelId > LAST_LITE_LEVEL
                || !Float.isFinite(minimumX) || !Float.isFinite(maximumX)
                || maximumX <= minimumX) {
            return null;
        }

        int assetGroup = ((levelId - 1) / LEVELS_PER_ASSET) + 1;
        String assetPath = String.format(Locale.US,
                "geometry_dash_plans/plans_%02d.txt", assetGroup);
        StringBuilder contents = new StringBuilder();
        try (InputStream input = context.getAssets().open(assetPath);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                contents.append(line).append('\n');
            }
        } catch (IOException error) {
            return null;
        }
        return parsePlan(contents.toString(), levelId, minimumX, maximumX);
    }

    /** Package-visible for deterministic parser tests. */
    static JSONArray parsePlan(String contents, int levelId,
                               float minimumX, float maximumX) {
        if (contents == null || levelId < FIRST_LEVEL || levelId > LAST_LITE_LEVEL
                || !Float.isFinite(minimumX) || !Float.isFinite(maximumX)
                || maximumX <= minimumX) {
            return null;
        }

        List<InputTransition> transitions = new ArrayList<>();
        boolean inSelectedLevel = false;
        boolean foundSelectedLevel = false;

        String[] lines = contents.split("\\r?\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.startsWith("LEVEL ")) {
                if (inSelectedLevel) break;
                inSelectedLevel = line.equals("LEVEL " + levelId);
                if (inSelectedLevel) foundSelectedLevel = true;
                continue;
            }
            if (!inSelectedLevel || !line.startsWith("input=")) continue;

            String value = line.substring("input=".length());
            String[] columns = value.split(",");
            if (columns.length != 2) return null;
            try {
                long tick = Long.parseLong(columns[0].trim());
                int pressed = Integer.parseInt(columns[1].trim());
                if (tick < 0L || (pressed != 0 && pressed != 1)
                        || (!transitions.isEmpty()
                        && tick < transitions.get(transitions.size() - 1).tick)) {
                    return null;
                }
                transitions.add(new InputTransition(tick, pressed));
            } catch (NumberFormatException error) {
                return null;
            }
        }

        if (!foundSelectedLevel || transitions.size() < 2) return null;

        long lastTick = transitions.get(transitions.size() - 1).tick;
        if (lastTick <= 0L) return null;

        JSONArray events = new JSONArray();
        long activePressTick = -1L;
        try {
            for (InputTransition transition : transitions) {
                if (transition.pressed == 1) {
                    if (activePressTick >= 0L) return null;
                    activePressTick = transition.tick;
                    continue;
                }

                if (activePressTick < 0L) continue;
                long holdTicks = Math.max(0L, transition.tick - activePressTick);
                float startX = mapTick(activePressTick, lastTick, minimumX, maximumX);
                JSONObject event = new JSONObject();
                if (holdTicks <= TAP_MAX_HOLD_TICKS) {
                    event.put("cueType", "TAP");
                    event.put("x", startX);
                } else {
                    float endX = mapTick(transition.tick, lastTick, minimumX, maximumX);
                    event.put("cueType", "HOLD");
                    event.put("startX", startX);
                    event.put("endX", endX);
                }
                event.put("pressTick", activePressTick);
                event.put("releaseTick", transition.tick);
                events.put(event);
                activePressTick = -1L;
            }
        } catch (JSONException error) {
            return null;
        }

        return events.length() > 0 ? events : null;
    }

    private static float mapTick(long tick, long lastTick,
                                 float minimumX, float maximumX) {
        float progress = Math.max(0f, Math.min(1f, tick / (float) lastTick));
        return minimumX + (maximumX - minimumX) * progress;
    }
}
