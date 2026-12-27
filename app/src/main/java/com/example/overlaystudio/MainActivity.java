package com.example.overlaystudio;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private TextView statusText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 48, 48, 48);

        TextView title = new TextView(this);
        title.setText("Overlay Studio");
        title.setTextSize(28);
        layout.addView(title);

        TextView description = new TextView(this);
        description.setText(
            "Your personal floating toolkit.\n\n" +
            "Enable permission to display controls over other apps."
        );
        description.setTextSize(16);
        layout.addView(description);

        statusText = new TextView(this);
        statusText.setTextSize(16);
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
                Toast.makeText(
                    this, "Permission already enabled!",
                    Toast.LENGTH_SHORT
                ).show();
            }
        });

        Button showButton = new Button(this);
        showButton.setText("Show floating control");
        layout.addView(showButton);

        showButton.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(
                    this, "Enable overlay permission first.",
                    Toast.LENGTH_SHORT
                ).show();
                return;
            }

            Intent serviceIntent = new Intent(this, OverlayService.class);
            startForegroundService(serviceIntent);
        });

        Button hideButton = new Button(this);
        hideButton.setText("Hide floating control");
        layout.addView(hideButton);

        hideButton.setOnClickListener(v -> {
            stopService(new Intent(this, OverlayService.class));
        });

        setContentView(layout);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void updateStatus() {
        if (statusText != null) {
            statusText.setText(
                Settings.canDrawOverlays(this)
                    ? "Overlay permission: ENABLED"
                    : "Overlay permission: NOT ENABLED"
            );
        }
    }
}