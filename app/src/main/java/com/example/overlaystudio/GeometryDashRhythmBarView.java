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
    private static final float WORLD_UNITS_PER_WIDTH = 360f;

    private static final int BACKGROUND = 0xD9161E2B;
    private static final int BORDER = 0x9952627A;
    private static final int TRACK = 0xFF9BAAC0;
    private static final int HIT_LINE = 0xFFFFD166;
    private static final int DOT = 0xFFFFFFFF;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final List<Float> spikePositions = new ArrayList<>();

    private float levelStartX;
    private float levelEndX;
    private float playerProgressX = Float.NaN;
    private float speedUnitsPerSecond =
            GeometryDashTiming.DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND;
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
                "Jump timing bar. The fixed vertical line is when to jump; white dots are calculated from the selected official level.");
    }

    /** Loads spike X coordinates from the selected official level's event sequence. */
    public void setLevelPattern(JSONArray events, float minimumX, float maximumX) {
        spikePositions.clear();
        patternLoaded = false;
        playerProgressX = Float.NaN;

        if (!Float.isFinite(minimumX) || !Float.isFinite(maximumX)
                || maximumX <= minimumX || events == null) {
            invalidate();
            return;
        }

        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event == null || !"SPIKE".equals(event.optString("category", ""))) {
                continue;
            }
            double x = event.optDouble("x", Double.NaN);
            if (Double.isFinite(x) && x >= minimumX && x <= maximumX) {
                spikePositions.add((float) x);
            }
        }

        Collections.sort(spikePositions, Comparator.naturalOrder());
        levelStartX = minimumX;
        levelEndX = maximumX;
        patternLoaded = true;
        invalidate();
    }

    /** Updates the player's map coordinate and measured scroll speed. */
    public void setPlayerProgress(float progressX, float speed) {
        if (!Float.isFinite(progressX) || !Float.isFinite(speed) || speed <= 0f) return;
        playerProgressX = Math.max(levelStartX, Math.min(levelEndX, progressX));
        speedUnitsPerSecond = Math.max(80f, Math.min(1200f, speed));
        invalidate();
    }

    public void clearPlayerProgress() {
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
        float hitX = left + (right - left) * HIT_LINE_RATIO;

        paint.setColor(TRACK);
        paint.setStrokeWidth(dp(2));
        canvas.drawLine(left, centerY, right, centerY, paint);

        // The jump marker never changes position or size.
        paint.setColor(HIT_LINE);
        paint.setStrokeWidth(dp(2.5f));
        canvas.drawLine(hitX, centerY - dp(12), hitX, centerY + dp(12), paint);

        if (!patternLoaded || !Float.isFinite(playerProgressX)) return;

        for (float spikeX : spikePositions) {
            float jumpCueX = GeometryDashTiming.jumpCueWorldX(
                    spikeX, speedUnitsPerSecond);
            float cueScreenX = GeometryDashRhythmTrack.cueScreenX(
                    jumpCueX, playerProgressX, width,
                    HIT_LINE_RATIO, WORLD_UNITS_PER_WIDTH);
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

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
