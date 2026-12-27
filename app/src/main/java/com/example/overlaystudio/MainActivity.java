package com.example.overlaystudio;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public class MainActivity extends Activity {
    private TextView statusText;
    private LinearLayout commandList;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(28), dp(20), dp(24));
        scroll.addView(layout);

        TextView title = new TextView(this);
        title.setText("Overlay Studio");
        title.setTextSize(28);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        layout.addView(title);

        TextView description = new TextView(this);
        description.setText(
                "Your personal floating toolkit. Enable overlay permission to display controls over other apps."
        );
        description.setTextSize(15);
        description.setPadding(0, dp(8), 0, dp(12));
        layout.addView(description);

        statusText = new TextView(this);
        statusText.setTextSize(14);
        statusText.setPadding(0, 0, 0, dp(12));
        layout.addView(statusText);

        Button permissionButton = new Button(this);
        permissionButton.setText("Enable overlay permission");
        layout.addView(permissionButton);

        permissionButton.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) {
                Intent intent = new Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())
                );
                startActivity(intent);
            } else {
                Toast.makeText(this, "Permission already enabled!", Toast.LENGTH_SHORT).show();
            }
        });

        Button showButton = new Button(this);
        showButton.setText("Show floating toolbox");
        layout.addView(showButton);
        showButton.setOnClickListener(v -> startOverlayService());

        Button hideButton = new Button(this);
        hideButton.setText("Hide floating toolbox");
        layout.addView(hideButton);
        hideButton.setOnClickListener(v ->
                stopService(new Intent(this, OverlayService.class)));

        TextView commandsTitle = new TextView(this);
        commandsTitle.setText("My commands");
        commandsTitle.setTextSize(22);
        commandsTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        commandsTitle.setPadding(0, dp(28), 0, dp(4));
        layout.addView(commandsTitle);

        TextView commandsDescription = new TextView(this);
        commandsDescription.setText(
                "Save JavaScript commands here, then switch each one ON or OFF. " +
                "Your commands stay on this phone."
        );
        commandsDescription.setTextSize(14);
        layout.addView(commandsDescription);

        Button addCommandButton = new Button(this);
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

    private void updateStatus() {
        if (statusText != null) {
            statusText.setText(Settings.canDrawOverlays(this)
                    ? "Overlay permission: ENABLED"
                    : "Overlay permission: NOT ENABLED");
        }
    }

    private void refreshCommands() {
        if (commandList == null) return;
        commandList.removeAllViews();

        List<CommandStore.Command> commands = CommandStore.getAll(this);
        if (commands.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No commands saved yet.");
            empty.setTextSize(14);
            empty.setPadding(0, dp(12), 0, dp(12));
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
        card.setPadding(dp(12), dp(8), dp(12), dp(8));
        card.setBackgroundColor(0xFFF0F2F6);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);

        LinearLayout nameColumn = new LinearLayout(this);
        nameColumn.setOrientation(LinearLayout.VERTICAL);

        TextView name = new TextView(this);
        name.setText(command.name);
        name.setTextSize(17);
        name.setTypeface(null, android.graphics.Typeface.BOLD);
        nameColumn.addView(name);

        TextView state = new TextView(this);
        state.setText(command.enabled ? "Enabled" : "Disabled");
        state.setTextSize(12);
        nameColumn.addView(state);

        top.addView(nameColumn, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        Switch enabledSwitch = new Switch(this);
        enabledSwitch.setText("ON");
        enabledSwitch.setChecked(command.enabled);
        top.addView(enabledSwitch);

        enabledSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked && !Settings.canDrawOverlays(this)) {
                button.setChecked(false);
                Toast.makeText(this, "Enable overlay permission first.", Toast.LENGTH_SHORT).show();
                Intent permissionIntent = new Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())
                );
                startActivity(permissionIntent);
                return;
            }

            CommandStore.setEnabled(this, command.id, checked);
            state.setText(checked ? "Enabled" : "Disabled");
            startOverlayService();
        });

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
        delete.setOnClickListener(v -> {
            CommandStore.delete(this, command.id);
            refreshCommands();
            startOverlayService();
        });

        card.addView(actions);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dp(8);
        commandList.addView(card, cardParams);
    }

    private void startOverlayService() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Enable overlay permission first.", Toast.LENGTH_SHORT).show();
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
