package com.example.overlaystudio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public class MainActivity extends Activity {
    private TextView statusText;
    private TextView commandSummary;
    private Button addCommandButton;
    private LinearLayout commandList;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xFFF5F7FA);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(28), dp(20), dp(28));
        scroll.addView(layout);

        TextView title = new TextView(this);
        title.setText("Overlay Studio");
        title.setTextSize(29);
        title.setTextColor(0xFF1B2638);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        layout.addView(title);

        TextView description = new TextView(this);
        description.setText(
                "Your floating toolbox, stopwatch, counter and custom JavaScript commands."
        );
        description.setTextSize(15);
        description.setTextColor(0xFF58677D);
        description.setPadding(0, dp(7), 0, dp(16));
        layout.addView(description);

        LinearLayout statusCard = new LinearLayout(this);
        statusCard.setOrientation(LinearLayout.VERTICAL);
        statusCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        statusCard.setBackgroundColor(0xFFE8EDF5);

        TextView statusTitle = new TextView(this);
        statusTitle.setText("OVERLAY PERMISSION");
        statusTitle.setTextSize(11);
        statusTitle.setTextColor(0xFF58677D);
        statusTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        statusCard.addView(statusTitle);

        statusText = new TextView(this);
        statusText.setTextSize(15);
        statusText.setTypeface(null, android.graphics.Typeface.BOLD);
        statusText.setPadding(0, dp(5), 0, 0);
        statusCard.addView(statusText);
        layout.addView(statusCard);

        Button permissionButton = new Button(this);
        permissionButton.setText("Enable overlay permission");
        layout.addView(permissionButton);
        permissionButton.setOnClickListener(v -> openOverlayPermission());

        Button restrictedSettingsButton = new Button(this);
        restrictedSettingsButton.setText("Fix Android's blocked overlay permission");
        layout.addView(restrictedSettingsButton);
        restrictedSettingsButton.setOnClickListener(v -> showRestrictedSettingsHelp());

        Button showButton = new Button(this);
        showButton.setText("Show floating toolbox");
        layout.addView(showButton);
        showButton.setOnClickListener(v -> startOverlayService());

        Button hideButton = new Button(this);
        hideButton.setText("Hide floating toolbox");
        layout.addView(hideButton);
        hideButton.setOnClickListener(v -> {
            stopService(new Intent(this, OverlayService.class));
            Toast.makeText(this, "Floating toolbox hidden.", Toast.LENGTH_SHORT).show();
        });

        Button screenAnalyzerButton = new Button(this);
        screenAnalyzerButton.setText("Open Screen Analyzer");
        layout.addView(screenAnalyzerButton);
        screenAnalyzerButton.setOnClickListener(v ->
                startActivity(new Intent(this, ScreenAnalyzerActivity.class)));

        TextView commandsTitle = new TextView(this);
        commandsTitle.setText("My commands");
        commandsTitle.setTextSize(23);
        commandsTitle.setTextColor(0xFF1B2638);
        commandsTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        commandsTitle.setPadding(0, dp(26), 0, dp(4));
        layout.addView(commandsTitle);

        commandSummary = new TextView(this);
        commandSummary.setTextSize(13);
        commandSummary.setTextColor(0xFF58677D);
        commandSummary.setPadding(0, 0, 0, dp(10));
        layout.addView(commandSummary);

        TextView commandsDescription = new TextView(this);
        commandsDescription.setText(
                "Save JavaScript commands on this phone. Switch each command ON or OFF. " +
                "Use Test code before enabling a script you have edited."
        );
        commandsDescription.setTextSize(14);
        commandsDescription.setTextColor(0xFF58677D);
        layout.addView(commandsDescription);

        addCommandButton = new Button(this);
        addCommandButton.setText("+ Add command");
        layout.addView(addCommandButton);
        addCommandButton.setOnClickListener(v ->
                startActivity(new Intent(this, CommandEditorActivity.class)));

        commandList = new LinearLayout(this);
        commandList.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        listParams.topMargin = dp(8);
        layout.addView(commandList, listParams);

        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
        refreshCommands();

        if (CommandStore.hasEnabled(this) && Settings.canDrawOverlays(this)) {
            startOverlayService();
        }
    }

    private void openOverlayPermission() {
        if (Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Overlay permission is already enabled.", Toast.LENGTH_SHORT)
                    .show();
            updateStatus();
            return;
        }

        Intent intent = new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()));
        startActivity(intent);
    }

    private void showRestrictedSettingsHelp() {
        new AlertDialog.Builder(this)
                .setTitle("Android blocked overlay access")
                .setMessage(
                        "Because Overlay Studio was installed from an APK, Android may block " +
                        "the Display over other apps permission until you approve restricted " +
                        "settings.\n\n" +
                        "1. Open App info.\n" +
                        "2. Tap the three-dot menu in the top-right.\n" +
                        "3. Choose Allow restricted settings.\n" +
                        "4. Return here and tap Enable overlay permission.\n" +
                        "5. Turn on Allow display over other apps."
                )
                .setPositiveButton("Open app info", (dialog, which) -> {
                    Intent intent = new Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName()));
                    startActivity(intent);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateStatus() {
        if (statusText == null) return;
        boolean enabled = Settings.canDrawOverlays(this);
        statusText.setText(enabled
                ? "Enabled. Overlay Studio can appear over other apps."
                : "Not enabled. Tap the button below to allow floating controls.");
        statusText.setTextColor(enabled ? 0xFF187447 : 0xFF9B5B14);
    }

    private void refreshCommands() {
        if (commandList == null) return;
        commandList.removeAllViews();

        List<CommandStore.Command> commands = CommandStore.getAll(this);
        int enabledCount = 0;
        for (CommandStore.Command command : commands) {
            if (command.enabled) enabledCount++;
        }
        if (commandSummary != null) {
            commandSummary.setText(commands.size() + " / " + CommandStore.MAX_COMMANDS
                    + " saved  •  " + enabledCount + " enabled");
        }
        if (addCommandButton != null) {
            boolean canAdd = commands.size() < CommandStore.MAX_COMMANDS;
            addCommandButton.setEnabled(canAdd);
            addCommandButton.setText(canAdd ? "+ Add command" : "Command limit reached");
        }

        if (commands.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No commands saved yet. Add one to create your first custom tool.");
            empty.setTextSize(14);
            empty.setTextColor(0xFF58677D);
            empty.setPadding(0, dp(14), 0, dp(14));
            commandList.addView(empty);
            return;
        }

        for (CommandStore.Command command : commands) {
            addCommandRow(command);
        }
    }

    private void addCommandRow(CommandStore.Command command) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(8));
        card.setBackgroundColor(0xFFE8EDF5);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);

        LinearLayout nameColumn = new LinearLayout(this);
        nameColumn.setOrientation(LinearLayout.VERTICAL);

        TextView name = new TextView(this);
        name.setText(command.name);
        name.setTextSize(17);
        name.setTextColor(0xFF1B2638);
        name.setTypeface(null, android.graphics.Typeface.BOLD);
        nameColumn.addView(name);

        TextView state = new TextView(this);
        state.setText(command.enabled ? "Active" : "Inactive");
        state.setTextSize(12);
        state.setTextColor(0xFF58677D);
        nameColumn.addView(state);

        top.addView(nameColumn, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        Switch enabledSwitch = new Switch(this);
        enabledSwitch.setText("ON");
        enabledSwitch.setChecked(command.enabled);
        top.addView(enabledSwitch);

        CompoundButton.OnCheckedChangeListener switchListener = (button, checked) -> {
            if (checked && !Settings.canDrawOverlays(this)) {
                button.setOnCheckedChangeListener(null);
                button.setChecked(false);
                button.setOnCheckedChangeListener(thisSwitchListener(enabledSwitch, command, state));
                Toast.makeText(this,
                        "Enable overlay permission before turning commands ON.",
                        Toast.LENGTH_LONG).show();
                openOverlayPermission();
                return;
            }

            boolean saved;
            try {
                saved = CommandStore.setEnabled(this, command.id, checked);
            } catch (RuntimeException error) {
                saved = false;
            }

            if (!saved) {
                button.setOnCheckedChangeListener(null);
                button.setChecked(command.enabled);
                button.setOnCheckedChangeListener(thisSwitchListener(enabledSwitch, command, state));
                Toast.makeText(this, "Could not save that command setting.", Toast.LENGTH_LONG)
                        .show();
                return;
            }

            command.enabled = checked;
            state.setText(checked ? "Active" : "Inactive");
            if (Settings.canDrawOverlays(this)) startOverlayService();
            refreshCommands();
        };
        enabledSwitch.setOnCheckedChangeListener(switchListener);

        card.addView(top);

        LinearLayout actions = new LinearLayout(this);
        Button edit = new Button(this);
        edit.setText("Edit");
        actions.addView(edit, new LinearLayout.LayoutParams(0, dp(44), 1));
        edit.setOnClickListener(v -> {
            Intent intent = new Intent(this, CommandEditorActivity.class);
            intent.putExtra(CommandEditorActivity.EXTRA_COMMAND_ID, command.id);
            startActivity(intent);
        });

        Button delete = new Button(this);
        delete.setText("Delete");
        actions.addView(delete, new LinearLayout.LayoutParams(0, dp(44), 1));
        delete.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Delete command?")
                .setMessage("Delete " + command.name + "? This cannot be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    boolean deleted = CommandStore.delete(this, command.id);
                    if (!deleted) {
                        Toast.makeText(this, "Could not delete that command.", Toast.LENGTH_LONG)
                                .show();
                    }
                    refreshCommands();
                    if (Settings.canDrawOverlays(this)) startOverlayService();
                })
                .show());

        card.addView(actions);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dp(8);
        commandList.addView(card, cardParams);
    }

    private CompoundButton.OnCheckedChangeListener thisSwitchListener(
            Switch enabledSwitch, CommandStore.Command command, TextView state) {
        return (button, checked) -> {
            if (checked && !Settings.canDrawOverlays(this)) {
                button.setOnCheckedChangeListener(null);
                button.setChecked(false);
                button.setOnCheckedChangeListener(thisSwitchListener(enabledSwitch, command, state));
                Toast.makeText(this, "Enable overlay permission first.", Toast.LENGTH_LONG).show();
                openOverlayPermission();
                return;
            }

            boolean saved;
            try {
                saved = CommandStore.setEnabled(this, command.id, checked);
            } catch (RuntimeException error) {
                saved = false;
            }
            if (!saved) {
                button.setOnCheckedChangeListener(null);
                button.setChecked(command.enabled);
                button.setOnCheckedChangeListener(thisSwitchListener(enabledSwitch, command, state));
                Toast.makeText(this, "Could not save that command setting.", Toast.LENGTH_LONG)
                        .show();
                return;
            }
            command.enabled = checked;
            state.setText(checked ? "Active" : "Inactive");
            if (Settings.canDrawOverlays(this)) startOverlayService();
            refreshCommands();
        };
    }

    private void startOverlayService() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Enable overlay permission first.", Toast.LENGTH_SHORT).show();
            openOverlayPermission();
            return;
        }

        Intent intent = new Intent(this, OverlayService.class);
        intent.setAction(OverlayService.ACTION_SYNC_COMMANDS);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }
}
