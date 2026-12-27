package com.example.overlaystudio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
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
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class OverlayService extends Service {
    public static final String ACTION_SYNC_COMMANDS = "com.example.overlaystudio.SYNC_COMMANDS";

    private static final String CHANNEL_ID = "overlay_studio_channel";
    private static final int NOTIFICATION_ID = 1;
    private static final int DEFAULT_CARD_COLOR = Color.rgb(25, 31, 45);

    private WindowManager windowManager;
    private View floatingView;
    private LayoutParams params;
    private LinearLayout toolsPanel;
    private LinearLayout customButtonsPanel;
    private LinearLayout toolboxCard;
    private TextView timerText;
    private TextView counterText;
    private TextView scriptStatusText;
    private Button timerButton;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long elapsedBeforeStart = 0L;
    private long startedAt = 0L;
    private boolean timerRunning = false;
    private int counter = 0;
    private boolean destroying = false;

    private final LinkedHashMap<String, CommandRuntime> commandRuntimes =
            new LinkedHashMap<>();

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
        Float opacity = 1.0f;
        final List<CustomButton> buttons = new ArrayList<>();
    }

    private static final class CommandRuntime {
        String code;
        CommandEffects effects;
        CommandScriptEngine.Session session;
    }

    private final Runnable timerTick = new Runnable() {
        @Override
        public void run() {
            if (timerText != null && timerRunning) {
                long elapsed = elapsedBeforeStart + (System.currentTimeMillis() - startedAt);
                long seconds = elapsed / 1000L;
                timerText.setText(String.format(Locale.getDefault(), "%02d:%02d",
                        seconds / 60L, seconds % 60L));
                handler.postDelayed(this, 500L);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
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
        syncEnabledCommands();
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
        card.setBackground(roundedBackground(DEFAULT_CARD_COLOR, Color.rgb(90, 135, 230)));
        card.setElevation(dp(8));
        toolboxCard = card;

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

        customButtonsPanel = new LinearLayout(this);
        customButtonsPanel.setOrientation(LinearLayout.VERTICAL);
        toolsPanel.addView(customButtonsPanel);

        card.addView(toolsPanel);

        Button closeButton = makeButton("Close toolbox");
        closeButton.setTextColor(Color.WHITE);
        closeButton.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(Color.rgb(150, 55, 65)));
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
                        if (moved) {
                            params.x = initialX + (int) dx;
                            params.y = initialY + (int) dy;
                            if (floatingView != null) {
                                windowManager.updateViewLayout(floatingView, params);
                            }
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
            applyScriptEffects();
        } catch (WindowManager.BadTokenException | SecurityException error) {
            floatingView = null;
            toolboxCard = null;
            stopSelf();
        }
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
                    throw new IllegalArgumentException(
                            "Use a colour such as #263F70.");
                }
            }

            @Override
            public void setOpacity(double opacity) {
                effects.opacity = (float) Math.max(0.15, Math.min(1.0, opacity));
                applyScriptEffects();
            }

            @Override
            public void addButton(String label, Runnable action) {
                if (effects.buttons.size() >= 8) {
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
                effects.opacity = 1.0f;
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

        for (CommandRuntime runtime : commandRuntimes.values()) {
            if (runtime.effects == null) continue;
            if (runtime.effects.text != null) text = runtime.effects.text;
            if (runtime.effects.color != null) color = runtime.effects.color;
            if (runtime.effects.opacity != null) opacity = runtime.effects.opacity;
            buttons.addAll(runtime.effects.buttons);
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

    @Override
    public void onDestroy() {
        destroying = true;
        handler.removeCallbacks(timerTick);
        timerRunning = false;

        for (CommandRuntime runtime : commandRuntimes.values()) {
            try {
                if (runtime.session != null) runtime.session.disable();
            } catch (Exception ignored) {
                // Service shutdown must continue even if a user's command fails.
            }
        }
        commandRuntimes.clear();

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
        scriptStatusText = null;
        stopForeground(true);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
