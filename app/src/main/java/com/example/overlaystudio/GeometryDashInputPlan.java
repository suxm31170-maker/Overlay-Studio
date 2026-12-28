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
 * Loads bundled reference button schedules for the 21 official Lite levels.
 *
 * Schedules are expressed in Geometry Dash's 240 Hz physics ticks. This first
 * experiment maps tick fractions linearly onto imported level X bounds. The
 * mapping and the Windows-origin schedules are not verified against Lite on
 * Android, so they are reference cues rather than guaranteed clear instructions.
 */
public final class GeometryDashInputPlan {
    private static final int FIRST_LEVEL = 1;
    private static final int LAST_LITE_LEVEL = 21;
    private static final int LEVELS_PER_ASSET = 3;
    private static final int TAP_MAX_HOLD_TICKS = 2;

    private GeometryDashInputPlan() { }

    static final class Cue {
        final String type;
        final float x;
        final float startX;
        final float endX;

        private Cue(String type, float x, float startX, float endX) {
            this.type = type;
            this.x = x;
            this.startX = startX;
            this.endX = endX;
        }

        static Cue tap(float x) {
            return new Cue("TAP", x, Float.NaN, Float.NaN);
        }

        static Cue hold(float startX, float endX) {
            return new Cue("HOLD", Float.NaN, startX, endX);
        }
    }

    private static final class InputTransition {
        final long tick;
        final int pressed;

        InputTransition(long tick, int pressed) {
            this.tick = tick;
            this.pressed = pressed;
        }
    }

    /**
     * Returns a JSON cue sequence for an official Lite level, or null if its
     * bundled plan cannot be loaded so the caller can use the object-guide fallback.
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

        List<Cue> cues = parsePlan(contents.toString(), levelId, minimumX, maximumX);
        return toJsonArray(cues);
    }

    /** Pure parser exposed to package tests without Android JSON dependencies. */
    static List<Cue> parsePlan(String contents, int levelId,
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

            String[] columns = line.substring("input=".length()).split(",");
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

        List<Cue> cues = new ArrayList<>();
        long activePressTick = -1L;
        for (InputTransition transition : transitions) {
            if (transition.pressed == 1) {
                if (activePressTick >= 0L) return null;
                activePressTick = transition.tick;
                continue;
            }

            if (activePressTick < 0L) continue;
            long holdTicks = Math.max(0L, transition.tick - activePressTick);
            float startX = mapTick(activePressTick, lastTick, minimumX, maximumX);
            if (holdTicks <= TAP_MAX_HOLD_TICKS) {
                cues.add(Cue.tap(startX));
            } else {
                float endX = mapTick(transition.tick, lastTick, minimumX, maximumX);
                cues.add(Cue.hold(startX, endX));
            }
            activePressTick = -1L;
        }

        // Some reference plans deliberately finish with the button still held.
        // The game clears while that input is active, so preserve its final press
        // as a tap cue rather than discarding the entire level schedule.
        if (activePressTick >= 0L) {
            cues.add(Cue.tap(mapTick(activePressTick, lastTick, minimumX, maximumX)));
        }
        return cues.isEmpty() ? null : cues;
    }

    private static JSONArray toJsonArray(List<Cue> cues) {
        if (cues == null || cues.isEmpty()) return null;
        JSONArray events = new JSONArray();
        try {
            for (Cue cue : cues) {
                JSONObject event = new JSONObject();
                event.put("cueType", cue.type);
                if ("TAP".equals(cue.type)) {
                    event.put("x", cue.x);
                } else {
                    event.put("startX", cue.startX);
                    event.put("endX", cue.endX);
                }
                events.put(event);
            }
        } catch (JSONException error) {
            return null;
        }
        return events;
    }

    private static float mapTick(long tick, long lastTick,
                                 float minimumX, float maximumX) {
        float progress = Math.max(0f, Math.min(1f, tick / (float) lastTick));
        return minimumX + (maximumX - minimumX) * progress;
    }
}
