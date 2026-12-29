package com.example.overlaystudio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Minimal level-scripted timing lane.
 * The vertical marker stays fixed; dots are jump points calculated from
 * official level object coordinates and the player's current progress/speed.
 */
public final class GeometryDashRhythmBarView extends View {
    private static final float HIT_LINE_RATIO = 0.24f;
    private static final float LOOKAHEAD_SECONDS = 4.5f;
    private static final long TIMELINE_LOOKAHEAD_MS = 4500L;

    private static final int BACKGROUND = 0xD9161E2B;
    private static final int BORDER = 0x9952627A;
    private static final int TRACK = 0xFF9BAAC0;
    private static final int HIT_LINE = 0xFFFFD166;
    private static final int DOT = 0xFFFFFFFF;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final List<GeometryDashTiming.SpikePosition> spikePositions = new ArrayList<>();
    private final List<Float> planTapPositions = new ArrayList<>();
    private final List<HoldInterval> holdIntervals = new ArrayList<>();
    private final List<Long> timelineTapTimesMs = new ArrayList<>();
    private final List<HoldTimeInterval> timelineHoldIntervals = new ArrayList<>();
    private boolean timelineMode;
    private long timelineDurationMs;
    private long timelineElapsedMs;

    private static final class HoldTimeInterval {
        final long startMs;
        final long endMs;

        HoldTimeInterval(long startMs, long endMs) {
            this.startMs = startMs;
            this.endMs = endMs;
        }
    }

    /** A scheduled hold: press at startX and release at endX. */
    private static final class HoldInterval {
        final float startX;
        final float endX;

        HoldInterval(float startX, float endX) {
            this.startX = startX;
            this.endX = endX;
        }
    }

    private float levelStartX;
    private float levelEndX;
    private float playerProgressX = Float.NaN;
    private float speedUnitsPerSecond =
            GeometryDashTiming.DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND;
    private float worldUnitsPerWidth =
            GeometryDashTiming.DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND * LOOKAHEAD_SECONDS;
    private boolean patternLoaded;

    public GeometryDashRhythmBarView(Context context) {
        super(context);
        init();
    }

    public GeometryDashRhythmBarView(Context context, android.util.AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public GeometryDashRhythmBarView(
            Context context, android.util.AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        setContentDescription(
                "Timing bar. White dots mark tap cues. Longer white dashes mark scheduled holds: press when the dash starts at the line and release when it ends.");
    }

    /** Loads tap points and explicit press-to-release intervals from the level cue sequence. */
    public void setLevelPattern(JSONArray events, float minimumX, float maximumX) {
        spikePositions.clear();
        planTapPositions.clear();
        holdIntervals.clear();
        timelineTapTimesMs.clear();
        timelineHoldIntervals.clear();
        timelineDurationMs = 0L;
        timelineElapsedMs = 0L;
        patternLoaded = false;
        timelineMode = false;
        playerProgressX = Float.NaN;

        if (!Float.isFinite(minimumX) || !Float.isFinite(maximumX)
                || maximumX <= minimumX || events == null) {
            invalidate();
            return;
        }

        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event == null) continue;

            // A hold cue must contain both boundaries. The leading edge tells
            // the player when to press; the trailing edge tells them when to release.
            String cueType = event.optString(
                    "cueType", event.optString("action", ""));
            if ("TAP".equalsIgnoreCase(cueType)) {
                double x = event.optDouble("x", Double.NaN);
                if (Double.isFinite(x) && x >= minimumX && x <= maximumX) {
                    planTapPositions.add((float) x);
                }
                continue;
            }
            if ("HOLD".equalsIgnoreCase(cueType)) {
                double startX = event.optDouble(
                        "startX", event.optDouble("x", Double.NaN));
                double endX = event.optDouble("endX", Double.NaN);
                if (Double.isFinite(startX) && Double.isFinite(endX)
                        && startX >= minimumX && endX <= maximumX
                        && endX > startX) {
                    holdIntervals.add(new HoldInterval((float) startX, (float) endX));
                }
                continue;
            }

            String category = event.optString("category", "");
            String action = event.optString("action", "");
            double x = event.optDouble("x", Double.NaN);
            if (!Double.isFinite(x) || x < minimumX || x > maximumX) continue;

            // Orbs need a manual tap at alignment. Pads launch automatically;
            // saws require a separate avoidance model and are not guessed as jumps.
            if ("TAP_WHEN_ALIGNED".equalsIgnoreCase(action)
                    || category.endsWith("_ORB")) {
                planTapPositions.add((float) x);
            } else if ("SPIKE".equals(category)
                    || "PLAN_JUMP".equalsIgnoreCase(action)) {
                double y = event.optDouble("y", 0.0d);
                if (Double.isFinite(y)) {
                    spikePositions.add(new GeometryDashTiming.SpikePosition(
                            (float) x, (float) y));
                }
            }
        }

        List<GeometryDashTiming.SpikePosition> groupedSpikes =
                GeometryDashTiming.collapseSpikeClustersByLane(spikePositions);
        spikePositions.clear();
        spikePositions.addAll(groupedSpikes);
        spikePositions.sort((left, right) -> {
            int xOrder = Float.compare(left.x, right.x);
            return xOrder != 0 ? xOrder : Float.compare(left.y, right.y);
        });
        Collections.sort(planTapPositions, Comparator.naturalOrder());
        levelStartX = minimumX;
        levelEndX = maximumX;
        // Show the opening cues immediately. Waiting for the first OCR percentage
        // made a valid bundled plan look like an empty rhythm bar at level start.
        playerProgressX = minimumX;
        patternLoaded = true;
        invalidate();
    }

    /**
     * Builds a timestamped manual cue lane from the selected official level map.
     * Speed portals are integrated into the timeline, so the cue spacing changes
     * when the player's horizontal speed changes.
     */
    public void setTimedLevelPattern(JSONArray events,
                                     GeometryDashLevelTimeline timeline) {
        if (timeline == null) {
            clearPattern();
            return;
        }

        setLevelPattern(events, timeline.getLevelStartX(), timeline.getLevelEndX());
        timelineTapTimesMs.clear();
        timelineHoldIntervals.clear();
        timelineDurationMs = timeline.getDurationMs();
        timelineElapsedMs = 0L;

        if (!patternLoaded || timelineDurationMs <= 0L) {
            timelineMode = true;
            patternLoaded = false;
            invalidate();
            return;
        }

        for (float tapX : planTapPositions) {
            long cueTime = timeline.timeAtX(tapX);
            if (cueTime >= 0L && cueTime <= timelineDurationMs) {
                timelineTapTimesMs.add(cueTime);
            }
        }

        long jumpLeadMs = Math.round(
                GeometryDashTiming.INITIAL_JUMP_LEAD_SECONDS * 1000f);
        for (GeometryDashTiming.SpikePosition spike : spikePositions) {
            long cueTime = timeline.timeBeforeX(spike.x, jumpLeadMs);
            if (cueTime >= 0L && cueTime <= timelineDurationMs) {
                timelineTapTimesMs.add(cueTime);
            }
        }

        for (HoldInterval hold : holdIntervals) {
            long startMs = timeline.timeAtX(hold.startX);
            long endMs = timeline.timeAtX(hold.endX);
            if (startMs >= 0L && endMs > startMs && endMs <= timelineDurationMs) {
                timelineHoldIntervals.add(new HoldTimeInterval(startMs, endMs));
            }
        }

        Collections.sort(timelineTapTimesMs);
        Collections.sort(timelineHoldIntervals,
                Comparator.comparingLong(interval -> interval.startMs));
        timelineMode = true;
        patternLoaded = !timelineTapTimesMs.isEmpty()
                || !timelineHoldIntervals.isEmpty();
        invalidate();
    }

    private void clearPattern() {
        spikePositions.clear();
        planTapPositions.clear();
        holdIntervals.clear();
        timelineTapTimesMs.clear();
        timelineHoldIntervals.clear();
        patternLoaded = false;
        timelineMode = false;
        timelineDurationMs = 0L;
        timelineElapsedMs = 0L;
        playerProgressX = Float.NaN;
        invalidate();
    }

    /** Loads the original timed input pattern without converting it to fake map coordinates. */
    public void setTimelinePattern(JSONArray events, long durationMs) {
        spikePositions.clear();
        planTapPositions.clear();
        holdIntervals.clear();
        timelineTapTimesMs.clear();
        timelineHoldIntervals.clear();
        patternLoaded = false;
        timelineMode = true;
        timelineElapsedMs = 0L;
        timelineDurationMs = Math.max(0L, durationMs);

        if (events == null || timelineDurationMs <= 0L) {
            invalidate();
            return;
        }

        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event == null) continue;
            String type = event.optString("cueType", "").toUpperCase(java.util.Locale.ROOT);
            if ("TAP".equals(type)) {
                long at = event.optLong("timeMs", -1L);
                if (at >= 0L && at <= timelineDurationMs) timelineTapTimesMs.add(at);
            } else if ("HOLD".equals(type)) {
                long start = event.optLong("startTimeMs", -1L);
                long end = event.optLong("endTimeMs", -1L);
                if (start >= 0L && end > start && end <= timelineDurationMs) {
                    timelineHoldIntervals.add(new HoldTimeInterval(start, end));
                }
            }
        }

        Collections.sort(timelineTapTimesMs);
        Collections.sort(timelineHoldIntervals,
                Comparator.comparingLong(interval -> interval.startMs));
        patternLoaded = !timelineTapTimesMs.isEmpty() || !timelineHoldIntervals.isEmpty();
        invalidate();
    }

    /** Moves the time cursor. The same time delta always produces the same pixel delta. */
    public void setTimelineElapsedMs(long elapsedMs) {
        long next = Math.max(0L, Math.min(timelineDurationMs, elapsedMs));
        if (next == timelineElapsedMs) return;
        timelineElapsedMs = next;
        invalidate();
    }

    /** Updates the player's map coordinate and measured scroll speed. */
    public void setPlayerProgress(float progressX, float speed) {
        timelineMode = false;
        if (!Float.isFinite(progressX) || !Float.isFinite(speed) || speed <= 0f) return;
        playerProgressX = Math.max(levelStartX, Math.min(levelEndX, progressX));
        speedUnitsPerSecond = Math.max(80f, Math.min(1200f, speed));
        // Keep a fixed time horizon on screen. A speed portal changes the world
        // distance represented by the bar, not the pixel-per-second scrolling rate.
        worldUnitsPerWidth = speedUnitsPerSecond * LOOKAHEAD_SECONDS;
        invalidate();
    }

    public void clearPlayerProgress() {
        timelineMode = false;
        if (!Float.isNaN(playerProgressX)) {
            playerProgressX = Float.NaN;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float width = getWidth();
        float height = getHeight();
        if (width <= 0f || height <= 0f) return;

        rect.set(0f, 0f, width, height);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(BACKGROUND);
        canvas.drawRoundRect(rect, dp(10), dp(10), paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(BORDER);
        canvas.drawRoundRect(rect, dp(10), dp(10), paint);
        paint.setStyle(Paint.Style.FILL);

        float left = dp(12);
        float right = width - dp(12);
        float centerY = height * 0.5f;
        float hitX = width * HIT_LINE_RATIO;

        paint.setColor(TRACK);
        paint.setStrokeWidth(dp(2));
        canvas.drawLine(left, centerY, right, centerY, paint);

        // The jump marker never changes position or size.
        paint.setColor(HIT_LINE);
        paint.setStrokeWidth(dp(2.5f));
        canvas.drawLine(hitX, centerY - dp(12), hitX, centerY + dp(12), paint);

        if (!patternLoaded) return;
        if (timelineMode) {
            drawTimelineCues(canvas, left, right, hitX, centerY);
            return;
        }
        if (!Float.isFinite(playerProgressX)) return;

        for (float tapX : planTapPositions) {
            float cueScreenX = GeometryDashRhythmTrack.cueScreenX(
                    tapX, playerProgressX, width,
                    HIT_LINE_RATIO, worldUnitsPerWidth);
            if (!Float.isFinite(cueScreenX)
                    || cueScreenX < hitX - dp(2)
                    || cueScreenX > right + dp(2)) {
                continue;
            }

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(DOT);
            canvas.drawCircle(cueScreenX, centerY, dp(4.5f), paint);
        }

        for (HoldInterval hold : holdIntervals) {
            float holdStartScreenX = GeometryDashRhythmTrack.cueScreenX(
                    hold.startX, playerProgressX, width,
                    HIT_LINE_RATIO, worldUnitsPerWidth);
            float holdWidth = GeometryDashRhythmTrack.cueScreenWidth(
                    hold.startX, hold.endX, width,
                    HIT_LINE_RATIO, worldUnitsPerWidth);
            float holdEndScreenX = holdStartScreenX + holdWidth;
            if (!Float.isFinite(holdStartScreenX) || !Float.isFinite(holdEndScreenX)
                    || holdEndScreenX < left || holdStartScreenX > right) {
                continue;
            }

            // Clip at the lane edges without changing the interval's timing.
            rect.set(
                    Math.max(left, holdStartScreenX),
                    centerY - dp(3.5f),
                    Math.min(right, holdEndScreenX),
                    centerY + dp(3.5f));
            if (rect.width() <= 0f) continue;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(DOT);
            canvas.drawRoundRect(rect, dp(3.5f), dp(3.5f), paint);
        }

        for (GeometryDashTiming.SpikePosition spike : spikePositions) {
            float jumpCueX = GeometryDashTiming.jumpCueWorldX(
                    spike.x, speedUnitsPerSecond);
            float cueScreenX = GeometryDashRhythmTrack.cueScreenX(
                    jumpCueX, playerProgressX, width,
                    HIT_LINE_RATIO, worldUnitsPerWidth);
            if (!Float.isFinite(cueScreenX)
                    || cueScreenX < hitX - dp(2)
                    || cueScreenX > right + dp(2)) {
                continue;
            }

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(DOT);
            canvas.drawCircle(cueScreenX, centerY, dp(4.5f), paint);
        }
    }

    private void drawTimelineCues(Canvas canvas, float left, float right,
                                  float hitX, float centerY) {
        float usableWidth = right - hitX;
        if (usableWidth <= 0f || timelineDurationMs <= 0L
                || timelineElapsedMs >= timelineDurationMs) return;

        for (long cueTime : timelineTapTimesMs) {
            if (cueTime < timelineElapsedMs
                    || cueTime - timelineElapsedMs > TIMELINE_LOOKAHEAD_MS) continue;
            float cueX = GeometryDashTimelineTrack.cueScreenX(
                    cueTime, timelineElapsedMs, hitX, usableWidth,
                    TIMELINE_LOOKAHEAD_MS);
            if (!Float.isFinite(cueX) || cueX < hitX || cueX > right) continue;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(DOT);
            canvas.drawCircle(cueX, centerY, dp(4.5f), paint);
        }

        for (HoldTimeInterval hold : timelineHoldIntervals) {
            if (hold.endMs < timelineElapsedMs
                    || hold.startMs - timelineElapsedMs > TIMELINE_LOOKAHEAD_MS) continue;
            float startX = GeometryDashTimelineTrack.cueScreenX(
                    hold.startMs, timelineElapsedMs, hitX, usableWidth,
                    TIMELINE_LOOKAHEAD_MS);
            float endX = GeometryDashTimelineTrack.cueScreenX(
                    hold.endMs, timelineElapsedMs, hitX, usableWidth,
                    TIMELINE_LOOKAHEAD_MS);
            if (!Float.isFinite(startX) || !Float.isFinite(endX)) continue;

            rect.set(Math.max(hitX, startX), centerY - dp(3.5f),
                    Math.min(right, endX), centerY + dp(3.5f));
            if (rect.width() <= 0f) continue;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(DOT);
            canvas.drawRoundRect(rect, dp(3.5f), dp(3.5f), paint);
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
