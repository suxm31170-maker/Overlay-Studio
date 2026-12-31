package com.example.overlaystudio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.WindowManager.LayoutParams;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

public class OverlayService extends Service {
    public static final String ACTION_SYNC_COMMANDS =
            "com.example.overlaystudio.SYNC_COMMANDS";
    public static final String ACTION_SCREEN_ANALYSIS_STATUS =
            "com.example.overlaystudio.SCREEN_ANALYSIS_STATUS";
    public static final String ACTION_GEOMETRY_DASH_LEVEL_CHANGED =
            "com.example.overlaystudio.GEOMETRY_DASH_LEVEL_CHANGED";
    public static final String ACTION_GEOMETRY_DASH_LIVE_DETECTIONS =
            "com.example.overlaystudio.GEOMETRY_DASH_LIVE_DETECTIONS";
    public static final String EXTRA_LIVE_DETECTIONS = "live_detections";
    public static final String EXTRA_ANALYSIS_STATUS = "analysis_status";

    private static final String CHANNEL_ID = "overlay_studio_channel";
    private static final String PREFS_NAME = "overlay_studio_overlay";
    private static final int NOTIFICATION_ID = 1;
    private static final int DEFAULT_CARD_COLOR = Color.rgb(25, 31, 45);
    private static final int MAX_BUTTONS_PER_COMMAND = 8;
    private static final int MAX_VISIBLE_CUSTOM_BUTTONS = 16;

    private WindowManager windowManager;
    private View floatingView;
    private LayoutParams params;
    private LinearLayout toolsPanel;
    private BoundedScrollView toolsScrollView;
    private LinearLayout customButtonsPanel;
    private LinearLayout toolboxCard;
    private TextView timerText;
    private TextView counterText;
    private TextView scriptStatusText;
    private TextView screenAnalysisText;
    private View rhythmFloatingView;
    private LayoutParams rhythmFloatingParams;
    private LinearLayout rhythmFloatingCard;
    private static final long STEREO_MADNESS_DURATION_MS = 89_000L;

    private GeometryDashRhythmBarView geometryDashRhythmBarView;
    private GeometryDashLevelTimeline rhythmTimeline;
    private int rhythmTimelineLevelId = -1;
    private float rhythmTimelineCalibrationScale = Float.NaN;
    private boolean rhythmUsesInputPlan;
    private long rhythmInputPlanDurationMs;
    private float[] rhythmInputPlanBounds;
    private TextView geometryDashRhythmTitle;
    private TextView geometryDashRhythmStatus;
    private Button rhythmToggleButton;
    private boolean screenReceiverRegistered = false;
    private Button timerButton;
    private Button collapseButton;
    private Button closeButton;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long elapsedBeforeStart = 0L;
    private long startedAt = 0L;
    private boolean timerRunning = false;
    private int counter = 0;
    private boolean destroying = false;
    private boolean expanded = true;

    private final LinkedHashMap<String, CommandRuntime> commandRuntimes =
            new LinkedHashMap<>();

    private static final class BoundedScrollView extends ScrollView {
        private final int maximumHeight;

        BoundedScrollView(Context context, int maximumHeight) {
            super(context);
            this.maximumHeight = maximumHeight;
            setFillViewport(false);
            setVerticalScrollBarEnabled(true);
            setClipToPadding(true);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int cappedHeight = MeasureSpec.makeMeasureSpec(
                    maximumHeight, MeasureSpec.AT_MOST);
            super.onMeasure(widthMeasureSpec, cappedHeight);
        }
    }

    private static final class CustomButton {
        final String label;
        final Runnable action;

        CustomButton(String label, Runnable action) {
            this.label = label;
            this.action = action;
        }
    }

    private static final class CommandEffects {
        String text;
        Integer color;
        Float opacity;
        final List<CustomButton> buttons = new ArrayList<>();
    }

    private static final class CommandRuntime {
        String code;
        CommandEffects effects;
        CommandScriptEngine.Session session;
    }

    private final Runnable rhythmProgressTick = new Runnable() {
        @Override
        public void run() {
            if (destroying || geometryDashRhythmBarView == null) return;
            updateGeometryDashRhythmBar();
            handler.postDelayed(this, 16L);
        }
    };

    // Retry map-backed window creation while capture is active. This handles
    // Android finishing MediaProjection startup before the level cache is ready.
    private final Runnable rhythmPatternRetry = new Runnable() {
        @Override
        public void run() {
            refreshGeometryDashRhythmBar();
        }
    };

    private final Runnable timerTick = new Runnable() {
        @Override
        public void run() {
            if (timerText != null && timerRunning) {
                long elapsed = elapsedBeforeStart
                        + (SystemClock.elapsedRealtime() - startedAt);
                timerText.setText(formatElapsed(elapsed));
                handler.postDelayed(this, 250L);
            }
        }
    };

    private final BroadcastReceiver screenAnalysisReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (ACTION_GEOMETRY_DASH_LIVE_DETECTIONS.equals(intent.getAction())) {
                // Older app builds may still send this broadcast. Pattern mode ignores it.
                return;
            }
            if (ACTION_GEOMETRY_DASH_LEVEL_CHANGED.equals(intent.getAction())) {
                configureGeometryDashRhythmBar();
                updateGeometryDashRhythmBar();
                return;
            }
            if (!ACTION_SCREEN_ANALYSIS_STATUS.equals(intent.getAction())) return;
            String status = intent.getStringExtra(EXTRA_ANALYSIS_STATUS);
            if (screenAnalysisText != null && status != null) {
                screenAnalysisText.setText(status);
            }

            boolean captureActive = ScreenCaptureService.isCaptureRunning();
            if (!captureActive) {
                hideGeometryDashRhythmBar(false);
            } else if (geometryDashRhythmBarView == null) {
                // Screen capture starts after the overlay service. Show the bar
                // only after the capture service confirms that analysis is active.
                refreshGeometryDashRhythmBar();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        IntentFilter analysisFilter = new IntentFilter(ACTION_SCREEN_ANALYSIS_STATUS);
        analysisFilter.addAction(ACTION_GEOMETRY_DASH_LEVEL_CHANGED);
        analysisFilter.addAction(ACTION_GEOMETRY_DASH_LIVE_DETECTIONS);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenAnalysisReceiver, analysisFilter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(screenAnalysisReceiver, analysisFilter);
        }
        screenReceiverRegistered = true;
        android.content.SharedPreferences preferences =
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        counter = preferences.getInt("counter", 0);
        expanded = preferences.getBoolean("expanded", true);
        elapsedBeforeStart = Math.max(0L, preferences.getLong("elapsed_ms", 0L));

        // Recover a stopwatch that was running when Android stopped the service process.
        if (preferences.getBoolean("timer_running", false)) {
            long savedStart = preferences.getLong("timer_started_at", 0L);
            long now = SystemClock.elapsedRealtime();
            if (savedStart > 0L && now >= savedStart) {
                elapsedBeforeStart += now - savedStart;
            }
            saveTimerState(false);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Overlay permission is no longer enabled.", Toast.LENGTH_LONG)
                    .show();
            stopSelf();
            return START_NOT_STICKY;
        }

        createNotificationChannel();
        boolean geometryDashOnly = isGeometryDashOnlyMode();
        Notification notification = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Overlay Studio")
                .setContentText(geometryDashOnly
                        ? "Geometry Dash rhythm bar is active."
                        : "Your floating toolbox is active.")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        if (geometryDashOnly) {
            // Geometry Dash mode has one floating window: the rhythm bar.
            // Keep saved command scripts running in the service without showing toolbox UI.
            removeFloatingToolboxWindow();
            syncEnabledCommands();
        } else {
            if (floatingView == null) showFloatingToolbox();
            syncEnabledCommands();
        }
        refreshGeometryDashRhythmBar();
        return START_NOT_STICKY;
    }

    private boolean isGeometryDashOnlyMode() {
        String profile = getSharedPreferences(
                "overlay_studio_screen_capture", MODE_PRIVATE)
                .getString("selected_profile", ScreenCaptureService.PROFILE_GEOMETRY_DASH);
        return ScreenCaptureService.PROFILE_GEOMETRY_DASH.equals(profile);
    }

    private void removeFloatingToolboxWindow() {
        if (floatingView != null) {
            try {
                windowManager.removeView(floatingView);
            } catch (IllegalArgumentException | WindowManager.BadTokenException ignored) {
                // The toolbox may already have been detached by Android.
            }
        }
        floatingView = null;
        params = null;
        toolsPanel = null;
        toolsScrollView = null;
        customButtonsPanel = null;
        toolboxCard = null;
        timerText = null;
        counterText = null;
        scriptStatusText = null;
        timerButton = null;
        collapseButton = null;
        closeButton = null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Overlay Studio", NotificationManager.IMPORTANCE_LOW);
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.createNotificationChannel(channel);
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable roundedBackground(int color, int strokeColor) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(16));
        background.setStroke(dp(1), strokeColor);
        return background;
    }

    private TextView makeText(String value, float size, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        return text;
    }

    private Button makeButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(12);
        button.setAllCaps(false);
        return button;
    }

    private void showFloatingToolbox() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setBackground(roundedBackground(DEFAULT_CARD_COLOR, Color.rgb(90, 135, 230)));
        card.setElevation(dp(8));
        toolboxCard = card;

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = makeText("OVERLAY STUDIO", 13, Color.WHITE);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setContentDescription("Drag to move Overlay Studio");
        header.addView(title, new LinearLayout.LayoutParams(0, dp(42), 1));

        collapseButton = makeButton(expanded ? "−" : "+");
        collapseButton.setContentDescription(expanded ? "Collapse toolbox" : "Expand toolbox");
        header.addView(collapseButton, new LinearLayout.LayoutParams(dp(48), dp(42)));
        card.addView(header);

        toolsPanel = new LinearLayout(this);
        toolsPanel.setOrientation(LinearLayout.VERTICAL);

        TextView counterTitle = makeText("COUNTER", 11, Color.LTGRAY);
        counterTitle.setPadding(0, dp(8), 0, 0);
        toolsPanel.addView(counterTitle);

        LinearLayout counterRow = new LinearLayout(this);
        counterRow.setGravity(Gravity.CENTER_VERTICAL);
        counterText = makeText("Count: " + counter, 16, Color.WHITE);
        counterRow.addView(counterText, new LinearLayout.LayoutParams(0, dp(48), 1));

        Button addButton = makeButton("+1");
        counterRow.addView(addButton, new LinearLayout.LayoutParams(dp(76), dp(44)));
        addButton.setOnClickListener(v -> {
            if (counter == Integer.MAX_VALUE) {
                Toast.makeText(this, "Counter limit reached.", Toast.LENGTH_SHORT).show();
                return;
            }
            counter++;
            updateCounterDisplay();
        });

        Button resetCounter = makeButton("Reset");
        counterRow.addView(resetCounter, new LinearLayout.LayoutParams(dp(76), dp(44)));
        resetCounter.setOnClickListener(v -> {
            counter = 0;
            updateCounterDisplay();
        });
        toolsPanel.addView(counterRow);

        TextView timerTitle = makeText("STOPWATCH", 11, Color.LTGRAY);
        timerTitle.setPadding(0, dp(8), 0, 0);
        toolsPanel.addView(timerTitle);

        LinearLayout timerRow = new LinearLayout(this);
        timerRow.setGravity(Gravity.CENTER_VERTICAL);
        timerText = makeText(formatElapsed(elapsedBeforeStart), 20, Color.WHITE);
        timerRow.addView(timerText, new LinearLayout.LayoutParams(0, dp(48), 1));

        timerButton = makeButton("Start");
        timerRow.addView(timerButton, new LinearLayout.LayoutParams(dp(76), dp(44)));
        timerButton.setOnClickListener(v -> toggleTimer());

        Button resetTimerButton = makeButton("Reset");
        timerRow.addView(resetTimerButton, new LinearLayout.LayoutParams(dp(76), dp(44)));
        resetTimerButton.setOnClickListener(v -> resetTimer());
        toolsPanel.addView(timerRow);

        TextView commandsTitle = makeText("CUSTOM COMMANDS", 11, Color.LTGRAY);
        commandsTitle.setPadding(0, dp(10), 0, dp(2));
        toolsPanel.addView(commandsTitle);

        scriptStatusText = makeText("No active commands", 12, Color.WHITE);
        scriptStatusText.setPadding(0, dp(4), 0, dp(4));
        toolsPanel.addView(scriptStatusText);

        TextView screenAnalysisTitle = makeText("SCREEN ANALYZER", 11, Color.LTGRAY);
        screenAnalysisTitle.setPadding(0, dp(12), 0, dp(2));
        toolsPanel.addView(screenAnalysisTitle);

        screenAnalysisText = makeText(
                getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE)
                        .getString("last_status", "Not running"),
                12, Color.WHITE);
        screenAnalysisText.setPadding(0, dp(4), 0, dp(4));
        toolsPanel.addView(screenAnalysisText);

        rhythmToggleButton = makeButton("Hide Rhythm Bar");
        toolsPanel.addView(rhythmToggleButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        rhythmToggleButton.setOnClickListener(v -> {
            if (rhythmFloatingView == null) {
                showGeometryDashRhythmBar();
            } else {
                hideGeometryDashRhythmBar(true);
            }
        });
        updateRhythmToggleButton();

        customButtonsPanel = new LinearLayout(this);
        customButtonsPanel.setOrientation(LinearLayout.VERTICAL);
        toolsPanel.addView(customButtonsPanel);

        int maximumToolsHeight = Math.max(
                dp(180), (int) (getResources().getDisplayMetrics().heightPixels * 0.55f));
        toolsScrollView = new BoundedScrollView(this, maximumToolsHeight);
        toolsScrollView.addView(toolsPanel, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(toolsScrollView);

        closeButton = makeButton("Close toolbox");
        closeButton.setTextColor(Color.WHITE);
        closeButton.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(Color.rgb(150, 55, 65)));
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        closeParams.topMargin = dp(8);
        card.addView(closeButton, closeParams);
        closeButton.setOnClickListener(v -> stopSelf());

        toolsScrollView.setVisibility(expanded ? View.VISIBLE : View.GONE);
        closeButton.setVisibility(expanded ? View.VISIBLE : View.GONE);

        collapseButton.setOnClickListener(v -> {
            expanded = !expanded;
            toolsScrollView.setVisibility(expanded ? View.VISIBLE : View.GONE);
            closeButton.setVisibility(expanded ? View.VISIBLE : View.GONE);
            collapseButton.setText(expanded ? "−" : "+");
            collapseButton.setContentDescription(
                    expanded ? "Collapse toolbox" : "Expand toolbox");
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putBoolean("expanded", expanded)
                    .apply();
        });

        params = new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                LayoutParams.TYPE_APPLICATION_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;

        android.content.SharedPreferences preferences =
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        params.x = Math.max(0, preferences.getInt("x", dp(16)));
        params.y = Math.max(0, preferences.getInt("y", dp(120)));

        title.setOnTouchListener(new View.OnTouchListener() {
            private int initialX;
            private int initialY;
            private float touchX;
            private float touchY;
            private boolean moved;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x;
                        initialY = params.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        moved = false;
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - touchX;
                        float dy = event.getRawY() - touchY;
                        if (Math.abs(dx) > dp(4) || Math.abs(dy) > dp(4)) moved = true;
                        if (moved && floatingView != null) {
                            int screenWidth = getResources().getDisplayMetrics().widthPixels;
                            int screenHeight = getResources().getDisplayMetrics().heightPixels;
                            int viewWidth = toolboxCard.getWidth() > 0
                                    ? toolboxCard.getWidth() : dp(300);
                            int viewHeight = toolboxCard.getHeight() > 0
                                    ? toolboxCard.getHeight() : dp(420);

                            int maxX = Math.max(0, screenWidth - viewWidth);
                            int maxY = Math.max(0, screenHeight - viewHeight);
                            params.x = Math.max(0, Math.min(maxX, initialX + (int) dx));
                            params.y = Math.max(0, Math.min(maxY, initialY + (int) dy));

                            try {
                                windowManager.updateViewLayout(floatingView, params);
                            } catch (IllegalArgumentException | WindowManager.BadTokenException ignored) {
                                // The system may remove the overlay while it is being moved.
                            }
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        saveOverlayPosition();
                        return true;
                }
                return false;
            }
        });

        floatingView = card;
        try {
            windowManager.addView(floatingView, params);
            applyScriptEffects();
            if (geometryDashRhythmBarView != null) {
                handler.removeCallbacks(rhythmProgressTick);
                handler.post(rhythmProgressTick);
            }
        } catch (WindowManager.BadTokenException | SecurityException error) {
            floatingView = null;
            toolboxCard = null;
            stopSelf();
        }
    }

    private static final String RHYTHM_PREFS = "overlay_studio_rhythm_bar";

    private void refreshGeometryDashRhythmBar() {
        android.content.SharedPreferences preferences =
                getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE);
        String selectedProfile = preferences.getString("selected_profile",
                ScreenCaptureService.PROFILE_GEOMETRY_DASH);
        boolean visible = getSharedPreferences(RHYTHM_PREFS, MODE_PRIVATE)
                .getBoolean("visible", true);
        boolean captureActive = ScreenCaptureService.isCaptureRunning();

        if (!ScreenCaptureService.PROFILE_GEOMETRY_DASH.equals(selectedProfile)
                || !captureActive) {
            handler.removeCallbacks(rhythmPatternRetry);
            removeGeometryDashRhythmWindow();
            return;
        }

        if (!visible) {
            handler.removeCallbacks(rhythmPatternRetry);
            updateRhythmToggleButton();
            return;
        }

        if (rhythmFloatingView == null) {
            showGeometryDashRhythmBar();
            return;
        }

        configureGeometryDashRhythmBar();
        updateRhythmToggleButton();
    }

    private void showGeometryDashRhythmBar() {
        if (rhythmFloatingView != null) return;

        android.content.SharedPreferences capturePreferences =
                getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE);
        String selectedProfile = capturePreferences.getString("selected_profile",
                ScreenCaptureService.PROFILE_GEOMETRY_DASH);
        if (!ScreenCaptureService.PROFILE_GEOMETRY_DASH.equals(selectedProfile)) {
            Toast.makeText(this, "Select the Geometry Dash profile first.",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        int levelId = capturePreferences.getInt("geometry_dash_selected_level_id", 1);
        if (levelId < 1 || levelId > OfficialLevelLibrary.LITE_CLASSIC_LEVEL_COUNT) {
            levelId = 1;
        }

        JSONArray events = OfficialLevelLibrary.getLevelEventSequence(this, levelId);
        float[] levelBounds = OfficialLevelLibrary.getLevelXBounds(this, levelId);
        boolean hasStereoReferencePlan = hasStereoMadnessReferencePlan(levelId);
        boolean hasMapData = events != null && events.length() > 0
                && levelBounds != null && levelBounds.length >= 2
                && Float.isFinite(levelBounds[0]) && Float.isFinite(levelBounds[1])
                && levelBounds[1] > levelBounds[0];
        // Stereo Madness can be shown from its bundled schedule even if the
        // official-map cache is unavailable. Other levels still require map data.
        if (!hasStereoReferencePlan && !hasMapData) {
            handler.removeCallbacks(rhythmPatternRetry);
            handler.postDelayed(rhythmPatternRetry, 500L);
            return;
        }
        handler.removeCallbacks(rhythmPatternRetry);

        geometryDashRhythmBarView = new GeometryDashRhythmBarView(this);
        setGeometryDashLevelPattern(events, levelBounds, levelId);
        long existingRunStartAt = capturePreferences.getLong(
                "geometry_dash_timeline_start_at", 0L);
        long existingAnchorAt = capturePreferences.getLong(
                "geometry_dash_progress_anchor_at", 0L);
        float existingAnchorX = capturePreferences.getFloat(
                "geometry_dash_progress_anchor_x", -1f);
        boolean hasConfirmedPosition = existingRunStartAt > 0L
                && existingAnchorAt > 0L && Float.isFinite(existingAnchorX)
                && existingAnchorX >= 0f;
        // Never hide the complete guide while waiting for run detection.
        // Cues stay parked at the first level section until gameplay is confirmed.
        geometryDashRhythmBarView.setVisibility(View.VISIBLE);
        geometryDashRhythmBarView.setWaitingForRun(!hasConfirmedPosition);
        geometryDashRhythmTitle = null;
        geometryDashRhythmStatus = null;
        rhythmFloatingCard = null;

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int defaultX = dp(12);
        // Keep the cue lane below the top HUD / OCR scan bands so it cannot
        // cover the progress display or contaminate its own screen analysis.
        int maximumY = Math.max(0, screenHeight - dp(48));
        int defaultY = Math.min(maximumY,
                Math.max(dp(80), Math.round(screenHeight * 0.22f)));
        android.content.SharedPreferences positionPreferences =
                getSharedPreferences(RHYTHM_PREFS, MODE_PRIVATE);

        int barWidth = Math.min(dp(460), Math.max(dp(220), screenWidth - dp(24)));
        rhythmFloatingParams = new LayoutParams(
                barWidth,
                dp(48),
                LayoutParams.TYPE_APPLICATION_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        rhythmFloatingParams.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            android.hardware.input.InputManager inputManager =
                    getSystemService(android.hardware.input.InputManager.class);
            float systemLimit = inputManager != null
                    ? inputManager.getMaximumObscuringOpacityForTouch() : 0.8f;
            // Stay below the device limit so Android permits touches to reach the game.
            rhythmFloatingParams.alpha = Math.max(0f,
                    Math.min(0.75f, systemLimit - 0.05f));
        } else {
            rhythmFloatingParams.alpha = 0.75f;
        }
        rhythmFloatingParams.x = Math.max(0, Math.min(
                Math.max(0, screenWidth - barWidth),
                positionPreferences.getInt("x", defaultX)));
        // Ignore legacy draggable positions. Keep the lane in the reserved
        // upper strip so its own pixels never enter the lower-scene motion scan.
        rhythmFloatingParams.y = defaultY;

        // Passive overlay: all touch input passes through to the game.
        rhythmFloatingView = geometryDashRhythmBarView;
        try {
            windowManager.addView(rhythmFloatingView, rhythmFloatingParams);
            getSharedPreferences(RHYTHM_PREFS, MODE_PRIVATE).edit()
                    .putBoolean("visible", true)
                    .apply();
            updateRhythmToggleButton();
            handler.removeCallbacks(rhythmProgressTick);
            handler.post(rhythmProgressTick);
        } catch (WindowManager.BadTokenException | SecurityException error) {
            rhythmFloatingView = null;
            rhythmFloatingCard = null;
            rhythmFloatingParams = null;
            geometryDashRhythmBarView = null;
            geometryDashRhythmTitle = null;
            geometryDashRhythmStatus = null;
            Toast.makeText(this, "Could not display the floating rhythm bar.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private boolean hasStereoMadnessReferencePlan(int levelId) {
        if (levelId != 1) return false;
        JSONArray referencePlan = GeometryDashInputPlan.loadEvents(this, levelId);
        return referencePlan != null && referencePlan.length() > 0
                && GeometryDashInputPlan.getPlanDurationMs(this, levelId) > 0L;
    }

    private void setGeometryDashLevelPattern(
            JSONArray events, float[] levelBounds, int levelId) {
        rhythmTimelineLevelId = levelId;
        rhythmTimeline = null;
        rhythmUsesInputPlan = false;
        rhythmInputPlanDurationMs = 0L;
        rhythmInputPlanBounds = null;

        // Stereo Madness has a bundled reference tap/hold sequence. Use it as
        // a passive visual schedule so repeated staircase jumps are not lost
        // by the simplified spike-only object classifier.
        if (levelId == 1) {
            JSONArray referencePlan = GeometryDashInputPlan.loadEvents(this, levelId);
            long planDuration = GeometryDashInputPlan.getPlanDurationMs(this, levelId);
            if (referencePlan != null && referencePlan.length() > 0 && planDuration > 0L) {
                rhythmUsesInputPlan = true;
                rhythmInputPlanDurationMs = planDuration;
                rhythmInputPlanBounds = GeometryDashInputPlan.getDefaultLevelBounds();
                geometryDashRhythmBarView.setTimelinePattern(referencePlan, planDuration);
                geometryDashRhythmBarView.setWaitingForRun(true);
                return;
            }
        }

        if (levelBounds == null || levelBounds.length < 2
                || !Float.isFinite(levelBounds[0]) || !Float.isFinite(levelBounds[1])
                || levelBounds[1] <= levelBounds[0]) {
            rhythmTimeline = null;
            geometryDashRhythmBarView.setLevelPattern(null, 0f, 0f);
            return;
        }

        // Other levels keep using live map coordinates until their reference
        // plans are independently checked against the installed Android game.
        geometryDashRhythmBarView.setLevelPattern(
                events, levelBounds[0], levelBounds[1]);
    }

    private List<GeometryDashLevelTimeline.SpeedChange> getGeometryDashSpeedChanges(
            JSONArray events) {
        List<GeometryDashLevelTimeline.SpeedChange> changes = new ArrayList<>();
        if (events == null) return changes;

        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event == null) continue;
            String category = event.optString("category", "");
            float speed = GeometryDashLevelTimeline.speedForCategory(category);
            double x = event.optDouble("x", Double.NaN);
            if (Float.isFinite(speed) && Double.isFinite(x)) {
                changes.add(new GeometryDashLevelTimeline.SpeedChange((float) x, speed));
            }
        }
        return changes;
    }

    /**
     * Uses Stereo Madness's known 89-second normal run to calibrate the shared
     * map coordinate scale once. Every other level then uses its own speed portals.
     */
    private float getGeometryDashTimelineCalibrationScale() {
        if (Float.isFinite(rhythmTimelineCalibrationScale)
                && rhythmTimelineCalibrationScale > 0f) {
            return rhythmTimelineCalibrationScale;
        }

        float scale = 1f;
        JSONArray referenceEvents = OfficialLevelLibrary.getLevelEventSequence(this, 1);
        float[] referenceBounds = OfficialLevelLibrary.getLevelXBounds(this, 1);
        if (referenceEvents != null && referenceBounds != null
                && referenceBounds.length >= 2
                && referenceBounds[1] > referenceBounds[0]) {
            GeometryDashLevelTimeline reference = new GeometryDashLevelTimeline(
                    referenceBounds[0], referenceBounds[1],
                    getGeometryDashSpeedChanges(referenceEvents), 1f);
            scale = GeometryDashLevelTimeline.calibrationScale(
                    reference, STEREO_MADNESS_DURATION_MS);
        }

        rhythmTimelineCalibrationScale = scale;
        return scale;
    }

    private void configureGeometryDashRhythmBar() {
        if (geometryDashRhythmBarView == null) return;

        int levelId = getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE)
                .getInt("geometry_dash_selected_level_id", 1);
        if (levelId < 1 || levelId > OfficialLevelLibrary.LITE_CLASSIC_LEVEL_COUNT) return;

        JSONArray events = OfficialLevelLibrary.getLevelEventSequence(this, levelId);
        float[] levelBounds = OfficialLevelLibrary.getLevelXBounds(this, levelId);
        boolean hasMapData = events != null && events.length() > 0
                && levelBounds != null && levelBounds.length >= 2
                && Float.isFinite(levelBounds[0]) && Float.isFinite(levelBounds[1])
                && levelBounds[1] > levelBounds[0];
        if (!hasMapData && !hasStereoMadnessReferencePlan(levelId)) {
            geometryDashRhythmBarView.setLevelPattern(null, 0f, 0f);
            return;
        }

        setGeometryDashLevelPattern(events, levelBounds, levelId);
        geometryDashRhythmBarView.setVisibility(View.VISIBLE);
        geometryDashRhythmBarView.setWaitingForRun(true);
        getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE).edit()
                .putFloat("geometry_dash_progress_anchor_x", -1f)
                .putLong("geometry_dash_progress_anchor_at", 0L)
                .putFloat("geometry_dash_play_progress_percent", -1f)
                .putLong("geometry_dash_play_progress_at", 0L)
                .putLong("geometry_dash_plan_timeline_elapsed_ms", 0L)
                .putLong("geometry_dash_plan_timeline_anchor_at_ms", 0L)
                .putFloat("geometry_dash_plan_timeline_rate", 1f)
                .putFloat("geometry_dash_plan_timeline_correction_rate", 0f)
                .putLong("geometry_dash_plan_timeline_correction_duration_ms", 0L)
                .putFloat("geometry_dash_plan_timeline_progress_percent", -1f)
                .apply();
    }

    private void hideGeometryDashRhythmBar(boolean saveHiddenState) {
        handler.removeCallbacks(rhythmPatternRetry);
        handler.removeCallbacks(rhythmProgressTick);
        removeGeometryDashRhythmWindow();
        if (saveHiddenState) {
            getSharedPreferences(RHYTHM_PREFS, MODE_PRIVATE).edit()
                    .putBoolean("visible", false)
                    .apply();
        }
        updateRhythmToggleButton();
    }

    private void removeGeometryDashRhythmWindow() {
        handler.removeCallbacks(rhythmProgressTick);
        if (rhythmFloatingView != null) {
            try {
                windowManager.removeView(rhythmFloatingView);
            } catch (IllegalArgumentException | WindowManager.BadTokenException ignored) {
                // The window may already have been removed by Android.
            }
        }
        rhythmFloatingView = null;
        rhythmFloatingParams = null;
        rhythmFloatingCard = null;
        geometryDashRhythmBarView = null;
        geometryDashRhythmTitle = null;
        geometryDashRhythmStatus = null;
        updateRhythmToggleButton();
    }

    private void updateRhythmToggleButton() {
        if (rhythmToggleButton != null) {
            rhythmToggleButton.setText(
                    rhythmFloatingView == null ? "Show Rhythm Bar" : "Hide Rhythm Bar");
        }
    }

    private void attachRhythmDragHandle(View handle) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            private int initialX;
            private int initialY;
            private float touchX;
            private float touchY;
            private boolean moved;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (rhythmFloatingParams == null || rhythmFloatingView == null) return false;
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = rhythmFloatingParams.x;
                        initialY = rhythmFloatingParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - touchX;
                        float dy = event.getRawY() - touchY;
                        if (Math.abs(dx) > dp(3) || Math.abs(dy) > dp(3)) moved = true;
                        if (moved) {
                            int width = getResources().getDisplayMetrics().widthPixels;
                            int height = getResources().getDisplayMetrics().heightPixels;
                            int viewWidth = rhythmFloatingView.getWidth() > 0
                                    ? rhythmFloatingView.getWidth() : dp(320);
                            int viewHeight = rhythmFloatingView.getHeight() > 0
                                    ? rhythmFloatingView.getHeight() : dp(48);
                            rhythmFloatingParams.x = Math.max(0, Math.min(
                                    Math.max(0, width - viewWidth),
                                    initialX + Math.round(dx)));
                            rhythmFloatingParams.y = Math.max(0, Math.min(
                                    Math.max(0, height - viewHeight),
                                    initialY + Math.round(dy)));
                            try {
                                windowManager.updateViewLayout(
                                        rhythmFloatingView, rhythmFloatingParams);
                            } catch (IllegalArgumentException | WindowManager.BadTokenException ignored) {
                                // Android may remove overlay windows during a screen transition.
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (rhythmFloatingParams != null) {
                            getSharedPreferences(RHYTHM_PREFS, MODE_PRIVATE).edit()
                                    .putInt("x", rhythmFloatingParams.x)
                                    .putInt("y", rhythmFloatingParams.y)
                                    .apply();
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void updateGeometryDashRhythmBar() {
        if (geometryDashRhythmBarView == null) return;

        android.content.SharedPreferences preferences =
                getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE);
        if (!ScreenCaptureService.isCaptureRunning()) {
            hideGeometryDashRhythmBar(false);
            return;
        }

        long now = SystemClock.elapsedRealtime();
        long runStartAt = preferences.getLong("geometry_dash_timeline_start_at", 0L);
        long anchorAt = preferences.getLong("geometry_dash_progress_anchor_at", 0L);
        float anchorX = preferences.getFloat("geometry_dash_progress_anchor_x", -1f);
        long lastSceneMotionAt = preferences.getLong(
                "geometry_dash_last_scene_motion_at", 0L);

        if (rhythmFloatingView.getVisibility() != View.VISIBLE) {
            rhythmFloatingView.setVisibility(View.VISIBLE);
        }

        if (rhythmUsesInputPlan && rhythmInputPlanDurationMs > 0L) {
            long planElapsed = preferences.getLong(
                    "geometry_dash_plan_timeline_elapsed_ms", 0L);
            long planAnchorAt = preferences.getLong(
                    "geometry_dash_plan_timeline_anchor_at_ms", 0L);
            float planRate = preferences.getFloat(
                    "geometry_dash_plan_timeline_rate", 1f);
            float planCorrectionRate = preferences.getFloat(
                    "geometry_dash_plan_timeline_correction_rate", 0f);
            long planCorrectionDurationMs = preferences.getLong(
                    "geometry_dash_plan_timeline_correction_duration_ms", 0L);
            float planPercent = preferences.getFloat(
                    "geometry_dash_plan_timeline_progress_percent", -1f);

            long elapsedMs = GeometryDashProgressTimeline.estimateElapsedAt(
                    rhythmInputPlanDurationMs, planElapsed, planAnchorAt,
                    planRate, planCorrectionRate, planCorrectionDurationMs, now);
            if (elapsedMs < 0L || planPercent < 0f) {
                geometryDashRhythmBarView.setWaitingForRun(true);
                geometryDashRhythmBarView.setTimelinePaused(false);
                geometryDashRhythmBarView.setTimelineElapsedMs(0L);
                return;
            }

            geometryDashRhythmBarView.setWaitingForRun(false);
            geometryDashRhythmBarView.setTimelinePaused(
                    GeometryDashProgressTimeline.isPausedAt(planAnchorAt, planPercent, now));
            geometryDashRhythmBarView.setTimelineElapsedMs(elapsedMs);
            return;
        }

        boolean hasLivePosition = runStartAt > 0L && anchorAt > 0L
                && Float.isFinite(anchorX) && anchorX >= 0f && lastSceneMotionAt > 0L;
        if (!hasLivePosition) {
            geometryDashRhythmBarView.setWaitingForRun(true);
            return;
        }
        geometryDashRhythmBarView.setWaitingForRun(false);

        float speed = preferences.getFloat(
                "geometry_dash_speed_units_per_second",
                GeometryDashTiming.DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND);
        float progressX = GeometryDashTiming.advanceProgressWhileMoving(
                anchorX, speed, anchorAt, now, lastSceneMotionAt, 500L);
        if (!Float.isFinite(progressX)) return;
        geometryDashRhythmBarView.setPlayerProgress(progressX, speed);
    }

    private void saveOverlayPosition() {
        if (params == null) return;
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putInt("x", params.x)
                .putInt("y", params.y)
                .apply();
    }

    private void updateCounterDisplay() {
        if (counterText != null) counterText.setText("Count: " + counter);
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putInt("counter", counter)
                .apply();
    }

    private String formatElapsed(long elapsedMillis) {
        long totalSeconds = Math.max(0L, elapsedMillis / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds / 60L) % 60L;
        long seconds = totalSeconds % 60L;
        return String.format(Locale.getDefault(), "%02d:%02d:%02d",
                hours, minutes, seconds);
    }

    private void saveTimerState(boolean running) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putLong("elapsed_ms", elapsedBeforeStart)
                .putBoolean("timer_running", running)
                .putLong("timer_started_at", running ? startedAt : 0L)
                .apply();
    }

    private CommandScriptEngine.Host createHost(CommandEffects effects) {
        return new CommandScriptEngine.Host() {
            @Override
            public void toast(String message) {
                Toast.makeText(getApplicationContext(), message, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void setText(String text) {
                effects.text = text;
                applyScriptEffects();
            }

            @Override
            public void setColor(String color) {
                try {
                    effects.color = Color.parseColor(color);
                    applyScriptEffects();
                } catch (IllegalArgumentException error) {
                    throw new IllegalArgumentException("Use a colour such as #263F70.");
                }
            }

            @Override
            public void setOpacity(double opacity) {
                if (Double.isNaN(opacity) || Double.isInfinite(opacity)) {
                    throw new IllegalArgumentException("Opacity must be a number from 0.15 to 1.0.");
                }
                effects.opacity = (float) Math.max(0.15, Math.min(1.0, opacity));
                applyScriptEffects();
            }

            @Override
            public void addButton(String label, Runnable action) {
                if (effects.buttons.size() >= MAX_BUTTONS_PER_COMMAND) {
                    toast("A command can add up to 8 buttons.");
                    return;
                }
                effects.buttons.add(new CustomButton(label, action));
                applyScriptEffects();
            }

            @Override
            public void clearButtons() {
                effects.buttons.clear();
                applyScriptEffects();
            }

            @Override
            public void reset() {
                effects.text = null;
                effects.color = null;
                effects.opacity = null;
                effects.buttons.clear();
                applyScriptEffects();
            }
        };
    }

    private void syncEnabledCommands() {
        if (destroying) return;

        List<CommandStore.Command> enabled = new ArrayList<>();
        for (CommandStore.Command command : CommandStore.getAll(this)) {
            if (command.enabled) enabled.add(command);
        }

        LinkedHashMap<String, CommandStore.Command> enabledById = new LinkedHashMap<>();
        for (CommandStore.Command command : enabled) {
            enabledById.put(command.id, command);
        }

        Iterator<Map.Entry<String, CommandRuntime>> iterator =
                commandRuntimes.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<String, CommandRuntime> entry = iterator.next();
            CommandStore.Command updated = enabledById.get(entry.getKey());
            CommandRuntime runtime = entry.getValue();

            if (updated == null || !updated.code.equals(runtime.code)) {
                try {
                    if (runtime.session != null) runtime.session.disable();
                } catch (Exception error) {
                    showScriptError("Disable error", error);
                }
                iterator.remove();
            }
        }

        applyScriptEffects();

        for (CommandStore.Command command : enabled) {
            if (commandRuntimes.containsKey(command.id)) continue;

            CommandRuntime runtime = new CommandRuntime();
            runtime.code = command.code;
            runtime.effects = new CommandEffects();
            commandRuntimes.put(command.id, runtime);

            try {
                runtime.session = CommandScriptEngine.create(
                        command.code, createHost(runtime.effects));
                runtime.session.enable();
            } catch (Exception error) {
                commandRuntimes.remove(command.id);
                CommandStore.setEnabled(this, command.id, false);
                showScriptError("Command disabled: " + command.name, error);
            }
        }

        applyScriptEffects();
    }

    private void showScriptError(String title, Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) message = "Unknown script error.";
        if (message.length() > 120) message = message.substring(0, 120);
        Toast.makeText(this, title + ": " + message, Toast.LENGTH_LONG).show();
    }

    private void applyScriptEffects() {
        if (destroying || toolboxCard == null) return;

        String text = "No active commands";
        int color = DEFAULT_CARD_COLOR;
        float opacity = 1.0f;
        List<CustomButton> buttons = new ArrayList<>();

        // Later enabled commands override earlier style values; buttons are combined.
        for (CommandRuntime runtime : commandRuntimes.values()) {
            if (runtime.effects == null) continue;
            if (runtime.effects.text != null) text = runtime.effects.text;
            if (runtime.effects.color != null) color = runtime.effects.color;
            if (runtime.effects.opacity != null) opacity = runtime.effects.opacity;
            for (CustomButton button : runtime.effects.buttons) {
                if (buttons.size() >= MAX_VISIBLE_CUSTOM_BUTTONS) break;
                buttons.add(button);
            }
        }

        if (scriptStatusText != null) scriptStatusText.setText(text);
        toolboxCard.setBackground(roundedBackground(color, Color.rgb(90, 135, 230)));
        if (floatingView != null) floatingView.setAlpha(opacity);

        if (customButtonsPanel != null) {
            customButtonsPanel.removeAllViews();
            for (CustomButton item : buttons) {
                Button button = makeButton(item.label);
                LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
                customButtonsPanel.addView(button, buttonParams);
                button.setOnClickListener(v -> {
                    try {
                        item.action.run();
                    } catch (Exception error) {
                        showScriptError("Button error", error);
                    }
                });
            }
        }
    }

    private void toggleTimer() {
        if (timerRunning) {
            elapsedBeforeStart += SystemClock.elapsedRealtime() - startedAt;
            timerRunning = false;
            handler.removeCallbacks(timerTick);
            timerButton.setText("Start");
            timerText.setText(formatElapsed(elapsedBeforeStart));
            saveTimerState(false);
        } else {
            startedAt = SystemClock.elapsedRealtime();
            timerRunning = true;
            timerButton.setText("Pause");
            saveTimerState(true);
            handler.removeCallbacks(timerTick);
            handler.post(timerTick);
        }
    }

    private void resetTimer() {
        timerRunning = false;
        handler.removeCallbacks(timerTick);
        elapsedBeforeStart = 0L;
        startedAt = 0L;
        if (timerText != null) timerText.setText("00:00:00");
        if (timerButton != null) timerButton.setText("Start");
        saveTimerState(false);
    }

    @Override
    public void onDestroy() {
        destroying = true;
        handler.removeCallbacks(timerTick);
        handler.removeCallbacks(rhythmProgressTick);
        if (screenReceiverRegistered) {
            try {
                unregisterReceiver(screenAnalysisReceiver);
            } catch (IllegalArgumentException ignored) {
                // Receiver may already have been unregistered by the platform.
            }
            screenReceiverRegistered = false;
        }
        if (timerRunning) {
            elapsedBeforeStart += Math.max(
                    0L, SystemClock.elapsedRealtime() - startedAt);
        }
        timerRunning = false;
        saveTimerState(false);
        saveOverlayPosition();

        for (CommandRuntime runtime : commandRuntimes.values()) {
            try {
                if (runtime.session != null) runtime.session.disable();
            } catch (Exception ignored) {
                // Service shutdown must continue if a saved script has an error.
            }
        }
        commandRuntimes.clear();

        removeGeometryDashRhythmWindow();
        if (floatingView != null) {
            try {
                windowManager.removeView(floatingView);
            } catch (IllegalArgumentException ignored) {
                // The view may already have been removed by the system.
            }
            floatingView = null;
        }

        toolboxCard = null;
        customButtonsPanel = null;
        toolsScrollView = null;
        scriptStatusText = null;
        rhythmToggleButton = null;
        stopForeground(true);
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        handler.postDelayed(this::clampRhythmWindowToDisplay, 250L);
    }

    private void clampRhythmWindowToDisplay() {
        if (rhythmFloatingView == null || rhythmFloatingParams == null) return;
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        int viewWidth = rhythmFloatingView.getWidth() > 0
                ? rhythmFloatingView.getWidth() : dp(320);
        int viewHeight = rhythmFloatingView.getHeight() > 0
                ? rhythmFloatingView.getHeight() : dp(48);
        rhythmFloatingParams.x = Math.max(0, Math.min(
                Math.max(0, width - viewWidth), rhythmFloatingParams.x));
        rhythmFloatingParams.y = Math.max(0, Math.min(
                Math.max(0, height - viewHeight), rhythmFloatingParams.y));
        try {
            windowManager.updateViewLayout(rhythmFloatingView, rhythmFloatingParams);
        } catch (IllegalArgumentException | WindowManager.BadTokenException ignored) {
            // The window may be temporarily detached during rotation.
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
