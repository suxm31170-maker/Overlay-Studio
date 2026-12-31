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
 * Schedules are bundled in the APK and expressed in Geometry Dash's 240 Hz
 * physics ticks. They map onto normalized progress coordinates so the bar does
 * not need to import Geometry Dash's local level files. Windows-origin schedules
 * remain experimental on Android/Lite and are not guaranteed clear instructions.
 */
public final class GeometryDashInputPlan {
    private static final int FIRST_LEVEL = 1;
    private static final int LAST_LITE_LEVEL = 21;
    private static final int LEVELS_PER_ASSET = 3;
    private static final int TAP_MAX_HOLD_TICKS = 2;
    public static final float DEFAULT_MINIMUM_X = 0f;
    public static final float DEFAULT_MAXIMUM_X = 1000f;

    private GeometryDashInputPlan() { }

    /** Fresh normalized bounds for bundled schedules when no local map cache exists. */
    public static float[] getDefaultLevelBounds() {
        return new float[]{DEFAULT_MINIMUM_X, DEFAULT_MAXIMUM_X};
    }

    static final class Cue {
        final String type;
        final float x;
        final float startX;
        final float endX;
        final long timeMs;
        final long endTimeMs;

        private Cue(String type, float x, float startX, float endX,
                    long timeMs, long endTimeMs) {
            this.type = type;
            this.x = x;
            this.startX = startX;
            this.endX = endX;
            this.timeMs = timeMs;
            this.endTimeMs = endTimeMs;
        }

        static Cue tap(float x) {
            return new Cue("TAP", x, Float.NaN, Float.NaN, -1L, -1L);
        }

        static Cue tap(float x, long timeMs) {
            return new Cue("TAP", x, Float.NaN, Float.NaN, timeMs, -1L);
        }

        static Cue hold(float startX, float endX) {
            return new Cue("HOLD", Float.NaN, startX, endX, -1L, -1L);
        }

        static Cue hold(float startX, float endX, long startTimeMs, long endTimeMs) {
            return new Cue("HOLD", Float.NaN, startX, endX, startTimeMs, endTimeMs);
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
     * Returns a JSON cue sequence using normalized coordinates. This is the
     * standard path for bundled Lite schedules and requires no installed-game
     * level-file import.
     */
    public static JSONArray loadEvents(Context context, int levelId) {
        return loadEvents(context, levelId, DEFAULT_MINIMUM_X, DEFAULT_MAXIMUM_X);
    }

    /**
     * Checks every bundled Lite plan section before screen sharing is started.
     * Each plan file is read once, and every supported level must parse.
     */
    public static boolean areAllLitePlansAvailable(Context context) {
        if (context == null) return false;
        for (int group = 1; group <= 7; group++) {
            String assetPath = String.format(Locale.US,
                    "geometry_dash_plans/plans_%02d.txt", group);
            String contents = readPlanAsset(context, assetPath);
            if (contents == null) return false;
            int firstLevel = ((group - 1) * LEVELS_PER_ASSET) + 1;
            int lastLevel = Math.min(LAST_LITE_LEVEL, firstLevel + LEVELS_PER_ASSET - 1);
            for (int levelId = firstLevel; levelId <= lastLevel; levelId++) {
                List<Cue> cues = parsePlan(contents, levelId,
                        DEFAULT_MINIMUM_X, DEFAULT_MAXIMUM_X);
                if (cues == null || cues.isEmpty()) return false;
            }
        }
        return true;
    }

    /**
     * Returns a JSON cue sequence for an official Lite level, or null if its
     * bundled plan cannot be loaded.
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
        String contents = readPlanAsset(context, assetPath);
        if (contents == null) return null;

        List<Cue> cues = parsePlan(contents, levelId, minimumX, maximumX);
        return toJsonArray(cues);
    }

    private static String readPlanAsset(Context context, String assetPath) {
        StringBuilder contents = new StringBuilder();
        try (InputStream input = context.getAssets().open(assetPath);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                contents.append(line).append('\n');
            }
            return contents.toString();
        } catch (IOException error) {
            return null;
        }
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
                cues.add(Cue.tap(startX, ticksToMilliseconds(activePressTick)));
            } else {
                float endX = mapTick(transition.tick, lastTick, minimumX, maximumX);
                cues.add(Cue.hold(startX, endX,
                        ticksToMilliseconds(activePressTick),
                        ticksToMilliseconds(transition.tick)));
            }
            activePressTick = -1L;
        }

        // Some reference plans deliberately finish with the button still held.
        // The game clears while that input is active, so preserve its final press
        // as a tap cue rather than discarding the entire level schedule.
        if (activePressTick >= 0L) {
            cues.add(Cue.tap(mapTick(activePressTick, lastTick, minimumX, maximumX),
                    ticksToMilliseconds(activePressTick)));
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
                    if (cue.timeMs >= 0L) event.put("timeMs", cue.timeMs);
                } else {
                    event.put("startX", cue.startX);
                    event.put("endX", cue.endX);
                    if (cue.timeMs >= 0L) {
                        event.put("startTimeMs", cue.timeMs);
                        event.put("endTimeMs", cue.endTimeMs);
                    }
                }
                events.put(event);
            }
        } catch (JSONException error) {
            return null;
        }
        return events;
    }

    /** Returns the full reference-plan runtime, including the final release. */
    public static long getPlanDurationMs(Context context, int levelId) {
        if (context == null || levelId < FIRST_LEVEL || levelId > LAST_LITE_LEVEL) {
            return -1L;
        }
        int group = ((levelId - 1) / LEVELS_PER_ASSET) + 1;
        String assetPath = String.format(Locale.US,
                "geometry_dash_plans/plans_%02d.txt", group);
        String contents = readPlanAsset(context, assetPath);
        return parsePlanDurationMs(contents, levelId);
    }

    static long parsePlanDurationMs(String contents, int levelId) {
        if (contents == null || levelId < FIRST_LEVEL || levelId > LAST_LITE_LEVEL) {
            return -1L;
        }
        boolean inSelectedLevel = false;
        boolean foundSelectedLevel = false;
        long lastTick = -1L;
        for (String rawLine : contents.split("\\r?\\n")) {
            String line = rawLine.trim();
            if (line.startsWith("LEVEL ")) {
                if (inSelectedLevel) break;
                inSelectedLevel = line.equals("LEVEL " + levelId);
                if (inSelectedLevel) foundSelectedLevel = true;
                continue;
            }
            if (!inSelectedLevel || !line.startsWith("input=")) continue;
            String[] columns = line.substring("input=".length()).split(",");
            if (columns.length != 2) return -1L;
            try {
                long tick = Long.parseLong(columns[0].trim());
                int pressed = Integer.parseInt(columns[1].trim());
                if (tick < 0L || (pressed != 0 && pressed != 1)
                        || tick < lastTick) return -1L;
                lastTick = tick;
            } catch (NumberFormatException error) {
                return -1L;
            }
        }
        if (!foundSelectedLevel || lastTick <= 0L) return -1L;
        return ticksToMilliseconds(lastTick);
    }

    static long ticksToMilliseconds(long ticks) {
        return Math.round(ticks * (1000d / 240d));
    }

    /** Maps the live Geometry Dash HUD percentage to reference-plan elapsed time. */
    public static long elapsedAtProgressPercent(long durationMs, float progressPercent) {
        if (durationMs <= 0L || !Float.isFinite(progressPercent)) return -1L;
        float clamped = Math.max(0f, Math.min(100f, progressPercent));
        return Math.round(durationMs * (clamped / 100f));
    }

    /**
     * Keeps a reference schedule moving continuously from run start, using an
     * accepted HUD percentage only as a forward correction. Missing or stale
     * OCR readings therefore cannot freeze the timeline at its first cue.
     */
    public static long elapsedAtRunTime(long durationMs, long runStartAtMs, long nowMs,
                                        float progressPercent, long progressAtMs) {
        if (durationMs <= 0L || runStartAtMs <= 0L || nowMs <= 0L
                || nowMs < runStartAtMs) {
            return -1L;
        }

        long elapsedMs = GeometryDashPlaybackClock.elapsedMs(nowMs, runStartAtMs);
        if (Float.isFinite(progressPercent) && progressPercent >= 0f
                && progressAtMs >= runStartAtMs && progressAtMs <= nowMs) {
            long progressElapsedMs = elapsedAtProgressPercent(
                    durationMs, progressPercent);
            if (progressElapsedMs >= 0L) {
                elapsedMs = Math.max(elapsedMs, progressElapsedMs);
            }
        }
        return Math.min(durationMs, Math.max(0L, elapsedMs));
    }

    private static float mapTick(long tick, long lastTick,
                                 float minimumX, float maximumX) {
        float progress = Math.max(0f, Math.min(1f, tick / (float) lastTick));
        return minimumX + (maximumX - minimumX) * progress;
    }
}
