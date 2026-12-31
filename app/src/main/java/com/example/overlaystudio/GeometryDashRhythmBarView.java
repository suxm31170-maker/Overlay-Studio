package com.example.overlaystudio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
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
    private static final float LOOKAHEAD_SECONDS = 6.0f;
    private static final long TIMELINE_LOOKAHEAD_MS = 6000L;

    private static final int BACKGROUND = 0x99161E2B;
    private static final int BORDER = 0x9952627A;
    private static final int TRACK = 0xFF9BAAC0;
    private static final int HIT_LINE = 0xFFFFD166;
    private static final int JUMP_CUE = 0xFFFFA05A;
    private static final int ORB_CUE = 0xFF65D9FF;
    private static final int HOLD_CUE = 0xFF9BE7A5;
    private static final int MANUAL_BACKGROUND = 0xDD332F28;
    private static final int MANUAL_TEXT = 0xFFFFE0A6;
    private static final int NO_GUIDE_TEXT = 0xFFD4DCE8;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path cuePath = new Path();
    private final List<GeometryDashTiming.SpikePosition> spikePositions = new ArrayList<>();
    private final List<Float> planTapPositions = new ArrayList<>();
    private final List<HoldInterval> holdIntervals = new ArrayList<>();
    private final List<Long> timelineTapTimesMs = new ArrayList<>();
    private final List<Long> timelineJumpTimesMs = new ArrayList<>();
    private final List<HoldTimeInterval> timelineHoldIntervals = new ArrayList<>();
    private final List<ManualModeSection> manualModeSections = new ArrayList<>();
    private final List<ManualModeTimeSection> timelineManualModeSections = new ArrayList<>();
    private String currentManualModeLabel = "";
    private boolean timelineMode;
    private boolean timelineUsesInputPlan;
    private boolean waitingForRun;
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

    private static final class ManualModeSection {
        final float startX;
        final float endX;
        final String modeLabel;

        ManualModeSection(float startX, float endX, String modeLabel) {
            this.startX = startX;
            this.endX = endX;
            this.modeLabel = modeLabel;
        }
    }

    private static final class ManualModeTimeSection {
        final long startMs;
        final long endMs;
        final String modeLabel;

        ManualModeTimeSection(long startMs, long endMs, String modeLabel) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.modeLabel = modeLabel;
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
    private boolean timelinePaused;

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
                "Geometry Dash guide. Orange triangle means jump when it reaches the yellow line. "
                        + "Blue diamond means tap an orb when it reaches the yellow line. "
                        + "Green bar means hold from its start to its end. "
                        + "During a manual-mode notice, ignore cues and play the game yourself.");
    }

    /** Loads tap points and explicit press-to-release intervals from the level cue sequence. */
    public void setLevelPattern(JSONArray events, float minimumX, float maximumX) {
        spikePositions.clear();
        planTapPositions.clear();
        holdIntervals.clear();
        timelineTapTimesMs.clear();
        timelineJumpTimesMs.clear();
        timelineHoldIntervals.clear();
        manualModeSections.clear();
        timelineManualModeSections.clear();
        currentManualModeLabel = "";
        setContentDescription(
                "Geometry Dash guide. Orange triangle means jump at the yellow line. "
                        + "Blue diamond means tap an orb at the yellow line. "
                        + "Green bar means hold until it ends.");
        timelineDurationMs = 0L;
        timelineElapsedMs = 0L;
        patternLoaded = false;
        timelineMode = false;
        timelineUsesInputPlan = false;
        playerProgressX = Float.NaN;

        if (!Float.isFinite(minimumX) || !Float.isFinite(maximumX)
                || maximumX <= minimumX || events == null) {
            invalidate();
            return;
        }

        GeometryDashCueModeTracker modeTracker = new GeometryDashCueModeTracker();
        float manualStartX = Float.NaN;
        String manualLabel = "";

        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event == null) continue;

            String action = event.optString("action", "");
            double eventX = event.optDouble("x", Double.NaN);
            boolean wasCubeMode = modeTracker.isCubeMode();
            if (modeTracker.observePortalAction(action)) {
                boolean isCubeMode = modeTracker.isCubeMode();
                if (wasCubeMode && !isCubeMode && Double.isFinite(eventX)) {
                    manualStartX = (float) eventX;
                    manualLabel = modeTracker.getManualModeLabel();
                } else if (!wasCubeMode && isCubeMode && Double.isFinite(eventX)) {
                    if (Float.isFinite(manualStartX) && eventX > manualStartX) {
                        manualModeSections.add(new ManualModeSection(
                                manualStartX, (float) eventX, manualLabel));
                    }
                    manualStartX = Float.NaN;
                    manualLabel = "";
                } else if (!isCubeMode && Double.isFinite(eventX)
                        && !manualLabel.equals(modeTracker.getManualModeLabel())) {
                    if (Float.isFinite(manualStartX) && eventX > manualStartX) {
                        manualModeSections.add(new ManualModeSection(
                                manualStartX, (float) eventX, manualLabel));
                    }
                    manualStartX = (float) eventX;
                    manualLabel = modeTracker.getManualModeLabel();
                }
                continue;
            }

            // This guide only gives actionable cues in cube mode. Ship, ball,
            // wave, UFO, and unclassified mode sections are explicitly manual.
            if (!modeTracker.isCubeMode()) continue;

            // A hold cue must contain both boundaries. The leading edge tells
            // the player when to press; the trailing edge tells them when to release.
            String cueType = event.optString("cueType", action);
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

        if (Float.isFinite(manualStartX) && maximumX > manualStartX) {
            manualModeSections.add(new ManualModeSection(
                    manualStartX, maximumX, manualLabel));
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
        // A valid map with no supported cues must not look like a working guide.
        playerProgressX = minimumX;
        patternLoaded = !spikePositions.isEmpty()
                || !planTapPositions.isEmpty() || !holdIntervals.isEmpty();
        updateCurrentManualModeLabel(minimumX);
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
        timelineUsesInputPlan = false;
        timelineTapTimesMs.clear();
        timelineJumpTimesMs.clear();
        timelineHoldIntervals.clear();
        timelineManualModeSections.clear();
        timelineDurationMs = timeline.getDurationMs();
        timelineElapsedMs = 0L;

        if (timelineDurationMs <= 0L) {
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

        long jumpLeadMs = GeometryDashTiming.JUMP_CUE_LEAD_MS;
        for (GeometryDashTiming.SpikePosition spike : spikePositions) {
            long cueTime = timeline.timeBeforeX(spike.x, jumpLeadMs);
            if (cueTime >= 0L && cueTime <= timelineDurationMs) {
                timelineJumpTimesMs.add(cueTime);
            }
        }

        for (ManualModeSection section : manualModeSections) {
            long startMs = timeline.timeAtX(section.startX);
            long endMs = timeline.timeAtX(section.endX);
            if (startMs >= 0L && endMs > startMs && endMs <= timelineDurationMs) {
                timelineManualModeSections.add(
                        new ManualModeTimeSection(startMs, endMs, section.modeLabel));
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
        Collections.sort(timelineJumpTimesMs);
        Collections.sort(timelineHoldIntervals,
                Comparator.comparingLong(interval -> interval.startMs));
        Collections.sort(timelineManualModeSections,
                Comparator.comparingLong(section -> section.startMs));
        timelineMode = true;
        patternLoaded = !timelineTapTimesMs.isEmpty()
                || !timelineJumpTimesMs.isEmpty() || !timelineHoldIntervals.isEmpty();
        updateCurrentManualModeLabelFromTimeline(0L);
        invalidate();
    }

    private void clearPattern() {
        spikePositions.clear();
        planTapPositions.clear();
        holdIntervals.clear();
        timelineTapTimesMs.clear();
        timelineJumpTimesMs.clear();
        timelineHoldIntervals.clear();
        manualModeSections.clear();
        timelineManualModeSections.clear();
        currentManualModeLabel = "";
        patternLoaded = false;
        timelineUsesInputPlan = false;
        timelineMode = false;
        waitingForRun = false;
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
        timelineJumpTimesMs.clear();
        timelineHoldIntervals.clear();
        manualModeSections.clear();
        timelineManualModeSections.clear();
        currentManualModeLabel = "";
        patternLoaded = false;
        timelineMode = true;
        timelineUsesInputPlan = true;
        waitingForRun = true;
        timelinePaused = false;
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

    /** Keeps the passive lane visible while analysis waits for the real level to begin. */
    public void setWaitingForRun(boolean waiting) {
        if (waitingForRun == waiting) return;
        waitingForRun = waiting;
        invalidate();
    }

    /** Marks the lane paused after the HUD percentage stops advancing. */
    public void setTimelinePaused(boolean paused) {
        if (timelinePaused == paused) return;
        timelinePaused = paused;
        invalidate();
    }

    /** Moves the time cursor. The same time delta always produces the same pixel delta. */
    public void setTimelineElapsedMs(long elapsedMs) {
        long next = Math.max(0L, Math.min(timelineDurationMs, elapsedMs));
        if (next == timelineElapsedMs) return;
        timelineElapsedMs = next;
        updateCurrentManualModeLabelFromTimeline(next);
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
        updateCurrentManualModeLabel(playerProgressX);
        invalidate();
    }

    private void updateCurrentManualModeLabelFromTimeline(long elapsedMs) {
        String next = "";
        for (ManualModeTimeSection section : timelineManualModeSections) {
            if (elapsedMs >= section.startMs && elapsedMs < section.endMs) {
                next = section.modeLabel;
                break;
            }
        }
        setCurrentManualModeLabel(next);
    }

    private void updateCurrentManualModeLabel(float progressX) {
        String next = "";
        for (ManualModeSection section : manualModeSections) {
            if (progressX >= section.startX && progressX < section.endX) {
                next = section.modeLabel;
                break;
            }
        }
        setCurrentManualModeLabel(next);
    }

    private void setCurrentManualModeLabel(String next) {
        if (!next.equals(currentManualModeLabel)) {
            currentManualModeLabel = next;
            if (next.isEmpty()) {
                setContentDescription(
                        "Geometry Dash guide. Orange triangle means jump when it reaches "
                                + "the yellow line. Blue diamond means tap an orb at the line. "
                                + "Green bar means hold until the bar ends.");
            } else {
                setContentDescription("Manual " + next
                        + " section. Ignore the rhythm cues and play this section yourself.");
            }
        }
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
        float centerY = height * 0.69f;
        float hitX = width * HIT_LINE_RATIO;

        // The bundled Stereo Madness sequence contains tap times, not orb semantics.
        // Label its orange triangles as TAP rather than incorrectly calling them ORBs.
        float actionLabelX;
        if (timelineUsesInputPlan) {
            drawJumpSymbol(canvas, left + dp(4), dp(11), dp(4.5f));
            drawLegendText(canvas, "TAP", left + dp(12), dp(14), JUMP_CUE);
            actionLabelX = left + dp(52);
        } else {
            drawJumpSymbol(canvas, left + dp(4), dp(11), dp(4.5f));
            drawLegendText(canvas, "JUMP", left + dp(12), dp(14), JUMP_CUE);
            drawOrbSymbol(canvas, left + dp(51), dp(11), dp(3.8f));
            drawLegendText(canvas, "ORB", left + dp(59), dp(14), ORB_CUE);
            actionLabelX = left + dp(94);
        }
        if (!holdIntervals.isEmpty() || !timelineHoldIntervals.isEmpty()) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(HOLD_CUE);
            rect.set(actionLabelX, dp(8), actionLabelX + dp(10), dp(14));
            canvas.drawRoundRect(rect, dp(2), dp(2), paint);
            drawLegendText(canvas, "HOLD", actionLabelX + dp(14), dp(14), HOLD_CUE);
            actionLabelX += dp(55);
        }
        String timelineState = waitingForRun ? "WAITING FOR LEVEL"
                : timelinePaused ? "PAUSED" : "YELLOW = ACT";
        drawLegendText(canvas, timelineState, actionLabelX, dp(14), Color.WHITE);

        paint.setColor(TRACK);
        paint.setStrokeWidth(dp(2));
        canvas.drawLine(left, centerY, right, centerY, paint);

        // The yellow marker is the exact point where the player acts.
        paint.setColor(HIT_LINE);
        paint.setStrokeWidth(dp(2.5f));
        canvas.drawLine(hitX, centerY - dp(10), hitX, centerY + dp(10), paint);

        if (!currentManualModeLabel.isEmpty()) {
            drawManualModeNotice(canvas, left, right, centerY);
            return;
        }

        if (!patternLoaded) {
            paint.setColor(NO_GUIDE_TEXT);
            paint.setTextSize(dp(9));
            paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            canvas.drawText("NO ACTIONABLE CUE DATA",
                    left + dp(4), centerY + dp(3), paint);
            paint.setTypeface(Typeface.DEFAULT);
            return;
        }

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
            drawOrbSymbol(canvas, cueScreenX, centerY, dp(4.4f));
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

            rect.set(
                    Math.max(left, holdStartScreenX),
                    centerY - dp(3.5f),
                    Math.min(right, holdEndScreenX),
                    centerY + dp(3.5f));
            if (rect.width() <= 0f) continue;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(HOLD_CUE);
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
            drawJumpSymbol(canvas, cueScreenX, centerY, dp(5.4f));
        }
    }

    private void drawLegendText(Canvas canvas, String value,
                                float x, float baseline, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(dp(8));
        paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        canvas.drawText(value, x, baseline, paint);
        paint.setTypeface(Typeface.DEFAULT);
    }

    private void drawJumpSymbol(Canvas canvas, float x, float y, float size) {
        cuePath.reset();
        cuePath.moveTo(x, y - size);
        cuePath.lineTo(x - size * 0.9f, y + size * 0.75f);
        cuePath.lineTo(x + size * 0.9f, y + size * 0.75f);
        cuePath.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(JUMP_CUE);
        canvas.drawPath(cuePath, paint);
    }

    private void drawOrbSymbol(Canvas canvas, float x, float y, float size) {
        canvas.save();
        canvas.rotate(45f, x, y);
        rect.set(x - size, y - size, x + size, y + size);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ORB_CUE);
        canvas.drawRoundRect(rect, dp(1.5f), dp(1.5f), paint);
        canvas.restore();
    }

    private void drawManualModeNotice(Canvas canvas, float left, float right, float centerY) {
        rect.set(left, centerY - dp(10), right, centerY + dp(10));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(MANUAL_BACKGROUND);
        canvas.drawRoundRect(rect, dp(6), dp(6), paint);
        paint.setColor(MANUAL_TEXT);
        paint.setTextSize(dp(9));
        paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        String manualText = "MANUAL " + currentManualModeLabel + "  •  IGNORE CUES";
        float availableWidth = Math.max(dp(40), right - left - dp(8));
        while (paint.measureText(manualText) > availableWidth
                && paint.getTextSize() > dp(6)) {
            paint.setTextSize(paint.getTextSize() - dp(0.5f));
        }
        float textWidth = paint.measureText(manualText);
        float textX = left + Math.max(dp(4), (availableWidth - textWidth) * 0.5f);
        canvas.drawText(manualText, textX, centerY + dp(3), paint);
        paint.setTypeface(Typeface.DEFAULT);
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
            if (timelineUsesInputPlan) {
                drawJumpSymbol(canvas, cueX, centerY, dp(5.4f));
            } else {
                drawOrbSymbol(canvas, cueX, centerY, dp(4.4f));
            }
        }

        for (long cueTime : timelineJumpTimesMs) {
            if (cueTime < timelineElapsedMs
                    || cueTime - timelineElapsedMs > TIMELINE_LOOKAHEAD_MS) continue;
            float cueX = GeometryDashTimelineTrack.cueScreenX(
                    cueTime, timelineElapsedMs, hitX, usableWidth,
                    TIMELINE_LOOKAHEAD_MS);
            if (!Float.isFinite(cueX) || cueX < hitX || cueX > right) continue;
            drawJumpSymbol(canvas, cueX, centerY, dp(5.4f));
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
            paint.setColor(HOLD_CUE);
            canvas.drawRoundRect(rect, dp(3.5f), dp(3.5f), paint);
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
