package com.example.overlaystudio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * A compact, horizontal rhythm lane. Cues move toward a fixed hit line as the
 * supplied Geometry Dash world position advances.
 */
public final class GeometryDashRhythmBarView extends View {
    private static final float HIT_LINE_RATIO = 0.28f;
    private static final float DEFAULT_WORLD_UNITS_PER_WIDTH = 360f;

    private static final int BACKGROUND = 0xF0161E2B;
    private static final int BORDER = 0xFF52627A;
    private static final int TRACK = 0xFF75849A;
    private static final int HIT_LINE = 0xFFFFD166;
    private static final int HAZARD = 0xFFFF626D;
    private static final int ORB = 0xFF62D6FF;
    private static final int PAD = 0xFF65D69A;
    private static final int PORTAL = 0xFFB99BFF;
    private static final int TEXT = 0xFFE8EEF8;
    private static final int MUTED = 0xFF9BAAC0;

    private static final class Cue {
        final float x;
        final String category;
        final String label;

        Cue(float x, String category, String label) {
            this.x = x;
            this.category = category;
            this.label = label;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final List<Cue> cues = new ArrayList<>();
    private float progressX;
    private float worldUnitsPerWidth = DEFAULT_WORLD_UNITS_PER_WIDTH;
    private String emptyMessage = "Live obstacle scan starts when screen sharing is active.";
    private boolean liveMode = false;

    public GeometryDashRhythmBarView(Context context) {
        super(context);
        init();
    }

    public GeometryDashRhythmBarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public GeometryDashRhythmBarView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        setContentDescription("Geometry Dash scrolling rhythm bar preview");
    }

    public void setEvents(JSONArray events) {
        liveMode = false;
        setEventsInternal(events);
    }

    /**
     * Updates cues from objects detected in the current live game frame.
     * Each event x value is a horizontal screen percentage from 0 to 100.
     */
    public void setLiveDetections(JSONArray events) {
        liveMode = true;
        setEventsInternal(events);
    }

    private void setEventsInternal(JSONArray events) {
        cues.clear();
        if (events != null) {
            int count = Math.min(events.length(), 6000);
            for (int i = 0; i < count; i++) {
                JSONObject event = events.optJSONObject(i);
                if (event == null) continue;
                double rawX = event.optDouble("x", Double.NaN);
                if (!Double.isFinite(rawX) || rawX < -1000000d || rawX > 100000000d) continue;
                String category = event.optString("category", "UNKNOWN");
                String label = event.optString("label", category);
                cues.add(new Cue((float) rawX, category, label));
            }
        }
        invalidate();
    }

    public void setProgressX(float value) {
        if (!Float.isFinite(value)) return;
        progressX = value;
        invalidate();
    }

    public float getProgressX() {
        return progressX;
    }

    public void setWorldUnitsPerWidth(float value) {
        if (!Float.isFinite(value) || value < 40f || value > 10000f) return;
        worldUnitsPerWidth = value;
        invalidate();
    }

    public void setEmptyMessage(String value) {
        emptyMessage = value == null || value.trim().isEmpty()
                ? "No rhythm cues are available." : value;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float width = getWidth();
        float height = getHeight();
        if (width <= 0f || height <= 0f) return;

        rect.set(0f, 0f, width, height);
        paint.setColor(BACKGROUND);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(rect, dp(13), dp(13), paint);

        paint.setColor(BORDER);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        canvas.drawRoundRect(rect, dp(13), dp(13), paint);
        paint.setStyle(Paint.Style.FILL);

        float centerY = height * 0.55f;
        float left = dp(12);
        float right = width - dp(12);

        paint.setColor(TRACK);
        paint.setStrokeWidth(dp(2));
        canvas.drawLine(left, centerY, right, centerY, paint);

        for (int i = 1; i <= 3; i++) {
            float tickX = left + (right - left) * (i / 4f);
            paint.setColor(0x665D6C82);
            paint.setStrokeWidth(dp(1));
            canvas.drawLine(tickX, centerY - dp(12), tickX, centerY + dp(12), paint);
        }

        float hitX = width * HIT_LINE_RATIO;
        paint.setColor(HIT_LINE);
        paint.setStrokeWidth(dp(2));
        canvas.drawLine(hitX, dp(8), hitX, height - dp(8), paint);

        Path target = new Path();
        target.moveTo(hitX, dp(5));
        target.lineTo(hitX - dp(5), dp(12));
        target.lineTo(hitX + dp(5), dp(12));
        target.close();
        paint.setColor(HIT_LINE);
        canvas.drawPath(target, paint);

        paint.setTextSize(dp(9));
        paint.setTypeface(android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(HIT_LINE);
        canvas.drawText("HIT", hitX, height - dp(5), paint);

        if (cues.isEmpty()) {
            paint.setTextSize(dp(11));
            paint.setTypeface(android.graphics.Typeface.DEFAULT);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(MUTED);
            canvas.drawText(emptyMessage, width / 2f, height * 0.35f, paint);
            return;
        }

        boolean drewCue = false;
        float iconY = centerY;
        float visibleLeft = hitX - dp(16);
        float visibleRight = right + dp(16);

        for (Cue cue : cues) {
            float x;
            if (liveMode) {
                float normalized = Math.max(0f, Math.min(100f, cue.x)) / 100f;
                float playerAnchor = 0.22f;
                float approach = (normalized - playerAnchor) / (1f - playerAnchor);
                x = hitX + approach * (right - hitX);
            } else {
                x = GeometryDashRhythmTrack.cueScreenX(
                        cue.x, progressX, width, HIT_LINE_RATIO, worldUnitsPerWidth);
            }
            if (x < visibleLeft || x > visibleRight) continue;
            drewCue = true;
            drawCue(canvas, cue, x, iconY);
        }

        if (!drewCue) {
            paint.setTextSize(dp(10));
            paint.setTypeface(android.graphics.Typeface.DEFAULT);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(MUTED);
            canvas.drawText("No upcoming cues in this section", width * 0.66f,
                    height * 0.35f, paint);
        }
    }

    private void drawCue(Canvas canvas, Cue cue, float x, float y) {
        String category = cue.category == null ? "" : cue.category;
        int color;
        String shortLabel;
        if (category.equals("SPIKE")) {
            color = HAZARD;
            shortLabel = "JUMP";
        } else if (category.equals("SAW")) {
            color = HAZARD;
            shortLabel = "CHECK";
        } else if (category.endsWith("_ORB")) {
            color = ORB;
            shortLabel = "ORB";
        } else if (category.endsWith("_PAD")) {
            color = PAD;
            shortLabel = "PAD";
        } else if (category.contains("PORTAL") || category.startsWith("SPEED_")
                || category.startsWith("GRAVITY_")) {
            color = PORTAL;
            shortLabel = "SHIFT";
        } else if (category.equals("BLOCK")) {
            color = TEXT;
            shortLabel = "CHECK";
        } else {
            color = TEXT;
            shortLabel = "CUE";
        }

        float radius = dp(7);
        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);

        if (category.equals("SPIKE")) {
            Path triangle = new Path();
            triangle.moveTo(x, y - radius - dp(2));
            triangle.lineTo(x - radius, y + radius);
            triangle.lineTo(x + radius, y + radius);
            triangle.close();
            canvas.drawPath(triangle, paint);
        } else if (category.equals("SAW") || category.endsWith("_ORB")) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2.5f));
            canvas.drawCircle(x, y, radius, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(x, y, dp(2), paint);
        } else if (category.endsWith("_PAD")) {
            rect.set(x - radius, y - dp(5), x + radius, y + dp(5));
            canvas.drawRoundRect(rect, dp(3), dp(3), paint);
        } else {
            rect.set(x - dp(4), y - dp(10), x + dp(4), y + dp(10));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            canvas.drawRoundRect(rect, dp(4), dp(4), paint);
            paint.setStyle(Paint.Style.FILL);
        }

        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(dp(8));
        paint.setTypeface(android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
        paint.setColor(color);
        canvas.drawText(shortLabel, x, y + dp(23), paint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
