package com.example.overlaystudio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.WindowManager.LayoutParams;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.content.pm.ServiceInfo;

import java.util.Locale;

public class OverlayService extends Service {
    private static final String CHANNEL_ID = "overlay_studio_channel";
    private static final int NOTIFICATION_ID = 1;

    private WindowManager windowManager;
    private View floatingView;
    private LayoutParams params;
    private LinearLayout toolsPanel;
    private TextView timerText;
    private TextView counterText;
    private Button timerButton;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long elapsedBeforeStart = 0L;
    private long startedAt = 0L;
    private boolean timerRunning = false;
    private int counter = 0;

    private final Runnable timerTick = new Runnable() {
        @Override public void run() {
            if (timerText != null && timerRunning) {
                long elapsed = elapsedBeforeStart + (System.currentTimeMillis() - startedAt);
                long seconds = elapsed / 1000L;
                timerText.setText(String.format(Locale.getDefault(), "%02d:%02d",
                        seconds / 60L, seconds % 60L));
                handler.postDelayed(this, 500L);
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        createNotificationChannel();
        Notification notification = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Overlay Studio")
                .setContentText("Your floating toolbox is active.")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        if (floatingView == null) showFloatingToolbox();
        return START_NOT_STICKY;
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
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), strokeColor);
        return bg;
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
        card.setBackground(roundedBackground(Color.rgb(25, 31, 45), Color.rgb(90, 135, 230)));
        card.setElevation(dp(8));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = makeText("OVERLAY STUDIO", 13, Color.WHITE);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(40), 1));

        Button collapseButton = makeButton("−");
        header.addView(collapseButton, new LinearLayout.LayoutParams(dp(48), dp(40)));
        card.addView(header);

        toolsPanel = new LinearLayout(this);
        toolsPanel.setOrientation(LinearLayout.VERTICAL);

        TextView counterTitle = makeText("COUNTER", 11, Color.LTGRAY);
        counterTitle.setPadding(0, dp(8), 0, 0);
        toolsPanel.addView(counterTitle);

        LinearLayout counterRow = new LinearLayout(this);
        counterRow.setGravity(Gravity.CENTER_VERTICAL);
        counterText = makeText("Count: 0", 16, Color.WHITE);
        counterRow.addView(counterText, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button addButton = makeButton("+1");
        counterRow.addView(addButton, new LinearLayout.LayoutParams(dp(76), dp(44)));
        addButton.setOnClickListener(v -> {
            counter++;
            counterText.setText("Count: " + counter);
        });
        Button resetCounter = makeButton("Reset");
        counterRow.addView(resetCounter, new LinearLayout.LayoutParams(dp(76), dp(44)));
        resetCounter.setOnClickListener(v -> {
            counter = 0;
            counterText.setText("Count: 0");
        });
        toolsPanel.addView(counterRow);

        TextView timerTitle = makeText("STOPWATCH", 11, Color.LTGRAY);
        timerTitle.setPadding(0, dp(8), 0, 0);
        toolsPanel.addView(timerTitle);

        LinearLayout timerRow = new LinearLayout(this);
        timerRow.setGravity(Gravity.CENTER_VERTICAL);
        timerText = makeText("00:00", 20, Color.WHITE);
        timerRow.addView(timerText, new LinearLayout.LayoutParams(0, dp(48), 1));
        timerButton = makeButton("Start");
        timerRow.addView(timerButton, new LinearLayout.LayoutParams(dp(88), dp(44)));
        timerButton.setOnClickListener(v -> toggleTimer());
        Button resetTimer = makeButton("Reset");
        timerRow.addView(resetTimer, new LinearLayout.LayoutParams(dp(76), dp(44)));
        resetTimer.setOnClickListener(v -> resetTimer());
        toolsPanel.addView(timerRow);

        card.addView(toolsPanel);

        Button closeButton = makeButton("Close toolbox");
        closeButton.setTextColor(Color.WHITE);
        closeButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(150, 55, 65)));
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        closeParams.topMargin = dp(8);
        card.addView(closeButton, closeParams);
        closeButton.setOnClickListener(v -> stopSelf());

        collapseButton.setOnClickListener(v -> {
            boolean show = toolsPanel.getVisibility() != View.VISIBLE;
            toolsPanel.setVisibility(show ? View.VISIBLE : View.GONE);
            closeButton.setVisibility(show ? View.VISIBLE : View.GONE);
            collapseButton.setText(show ? "−" : "+");
        });

        params = new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                LayoutParams.TYPE_APPLICATION_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = dp(16);
        params.y = dp(120);

        header.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float touchX, touchY;
            private boolean moved;
            @Override public boolean onTouch(View view, MotionEvent event) {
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
                        if (moved) {
                            params.x = initialX + (int) dx;
                            params.y = initialY + (int) dy;
                            if (floatingView != null) windowManager.updateViewLayout(floatingView, params);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        return true;
                }
                return false;
            }
        });

        floatingView = card;
        try {
            windowManager.addView(floatingView, params);
        } catch (WindowManager.BadTokenException | SecurityException e) {
            floatingView = null;
            stopSelf();
        }
    }

    private void toggleTimer() {
        if (timerRunning) {
            elapsedBeforeStart += System.currentTimeMillis() - startedAt;
            timerRunning = false;
            handler.removeCallbacks(timerTick);
            timerButton.setText("Start");
        } else {
            startedAt = System.currentTimeMillis();
            timerRunning = true;
            timerButton.setText("Pause");
            handler.post(timerTick);
        }
    }

    private void resetTimer() {
        timerRunning = false;
        handler.removeCallbacks(timerTick);
        elapsedBeforeStart = 0L;
        startedAt = 0L;
        if (timerText != null) timerText.setText("00:00");
        if (timerButton != null) timerButton.setText("Start");
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(timerTick);
        timerRunning = false;
        if (floatingView != null) {
            windowManager.removeView(floatingView);
            floatingView = null;
        }
        stopForeground(true);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
