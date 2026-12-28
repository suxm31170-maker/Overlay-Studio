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
import java.util.Iterator;
import java.util.List;

/**
 * Minimal Geometry Dash timing lane: one fixed jump marker and dots for
 * confirmed spike detections. The marker never moves; detected dots are
 * tracked and smoothed between frames to reduce visual flicker.
 */
public final class GeometryDashRhythmBarView extends View {
    private static final float HIT_LINE_RATIO = 0.24f;
    private static final float PLAYER_SCREEN_X_PERCENT = 22f;
    private static final float MATCH_TOLERANCE_PERCENT = 13f;
    private static final int MAX_MISSED_FRAMES = 3;

    private static final int BACKGROUND = 0xD9161E2B;
    private static final int BORDER = 0x9952627A;
    private static final int TRACK = 0xFF9BAAC0;
    private static final int HIT_LINE = 0xFFFFD166;
    private static final int DOT = 0xFFFFFFFF;

    private static final class DetectionPoint {
        final float x;
        DetectionPoint(float x) { this.x = x; }
    }

    private static final class DotTrack {
        float x;
        int hits = 1;
        int missedFrames;
        DotTrack(float x) { this.x = x; }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final List<DotTrack> dotTracks = new ArrayList<>();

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
                "Jump timing bar. The vertical line is the jump point; white dots are possible spikes ahead.");
    }

    /**
     * Accept only spike detections. Match each new frame to existing dots,
     * smooth its position, and briefly retain confirmed dots through missed
     * frames so individual detector hiccups do not make the bar flicker.
     */
    public void setLiveDetections(JSONArray events) {
        List<DetectionPoint> detections = new ArrayList<>();
        if (events != null) {
            int count = Math.min(events.length(), 128);
            for (int i = 0; i < count; i++) {
                JSONObject event = events.optJSONObject(i);
                if (event == null || !"SPIKE".equals(event.optString("category", ""))) {
                    continue;
                }

                double rawX = event.optDouble("x", Double.NaN);
                double confidence = event.optDouble("confidence", 0.6d);
                if (!Double.isFinite(rawX) || rawX < PLAYER_SCREEN_X_PERCENT - 3f
                        || rawX > 100d || confidence < 0.56d) {
                    continue;
                }
                detections.add(new DetectionPoint((float) rawX));
            }
        }

        Collections.sort(detections, Comparator.comparingDouble(point -> point.x));

        // Remove near-identical boxes from the same frame.
        List<DetectionPoint> unique = new ArrayList<>();
        for (DetectionPoint point : detections) {
            if (unique.isEmpty()
                    || Math.abs(point.x - unique.get(unique.size() - 1).x) > 4.5f) {
                unique.add(point);
            }
        }

        boolean[] used = new boolean[unique.size()];
        for (DotTrack track : dotTracks) {
            int bestIndex = -1;
            float bestDistance = MATCH_TOLERANCE_PERCENT;
            for (int i = 0; i < unique.size(); i++) {
                if (used[i]) continue;
                float distance = Math.abs(track.x - unique.get(i).x);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestIndex = i;
                }
            }

            if (bestIndex >= 0) {
                float nextX = unique.get(bestIndex).x;
                // A little smoothing prevents detector box jitter while still
                // letting an approaching obstacle move steadily toward '|'.
                track.x = track.x * 0.58f + nextX * 0.42f;
                track.hits = Math.min(8, track.hits + 1);
                track.missedFrames = 0;
                used[bestIndex] = true;
            } else {
                track.missedFrames++;
            }
        }

        for (int i = 0; i < unique.size(); i++) {
            if (!used[i]) dotTracks.add(new DotTrack(unique.get(i).x));
        }

        Iterator<DotTrack> iterator = dotTracks.iterator();
        while (iterator.hasNext()) {
            DotTrack track = iterator.next();
            if (track.missedFrames > MAX_MISSED_FRAMES
                    || (track.hits < 2 && track.missedFrames > 0)
                    || track.x < PLAYER_SCREEN_X_PERCENT - 3f) {
                iterator.remove();
            }
        }
        invalidate();
    }

    public void clearLiveDetections() {
        if (!dotTracks.isEmpty()) {
            dotTracks.clear();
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

        // The timeline and jump marker have fixed positions at all times.
        paint.setColor(TRACK);
        paint.setStrokeWidth(dp(2));
        canvas.drawLine(left, centerY, right, centerY, paint);

        paint.setColor(HIT_LINE);
        paint.setStrokeWidth(dp(2.5f));
        canvas.drawLine(hitX, centerY - dp(12), hitX, centerY + dp(12), paint);

        // Only confirmed detections become dots. Their positions are sorted
        // naturally by the rendering order, never by changing labels/layout.
        List<DotTrack> visible = new ArrayList<>();
        for (DotTrack track : dotTracks) {
            if (track.hits >= 2 && track.missedFrames <= MAX_MISSED_FRAMES) {
                visible.add(track);
            }
        }
        Collections.sort(visible, Comparator.comparingDouble(track -> track.x));

        for (DotTrack track : visible) {
            float approach = (track.x - PLAYER_SCREEN_X_PERCENT)
                    / (100f - PLAYER_SCREEN_X_PERCENT);
            float x = hitX + approach * (right - hitX);
            if (x < hitX - dp(2) || x > right + dp(2)) continue;

            paint.setColor(DOT);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(x, centerY, dp(4.5f), paint);
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
