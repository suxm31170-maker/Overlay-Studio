package com.example.overlaystudio;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;

public class ScreenAnalyzerActivity extends Activity {
    private static final int REQUEST_SCREEN_CAPTURE = 4102;
    private static final String PREFS_NAME = "overlay_studio_screen_capture";
    private static final String KEY_PROFILE = "selected_profile";
    private static final String KEY_RHYTHM_LEVEL_ID = "geometry_dash_selected_level_id";

    private String selectedProfile = ScreenCaptureService.PROFILE_GEOMETRY_DASH;
    private TextView statusText;
    private Spinner levelSpinner;
    private Button mapActionButton;
    private boolean launchGameAfterCapture;
    private boolean levelPatternsReady;
    private boolean loadingLevelMaps;
    private String levelPatternError =
            "Official level maps have not finished loading yet.";

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        android.content.SharedPreferences preferences =
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        selectedProfile = ScreenCaptureService.PROFILE_GEOMETRY_DASH;
        preferences.edit().putString(KEY_PROFILE, selectedProfile).apply();

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xFFF5F7FA);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(26), dp(20), dp(28));
        scroll.addView(layout);

        TextView title = new TextView(this);
        title.setText("Screen Analyzer");
        title.setTextSize(28);
        title.setTextColor(0xFF1B2638);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        layout.addView(title);

        TextView description = new TextView(this);
        description.setText(
                "The rhythm bar uses actual spike and saw positions from the installed " +
                "Geometry Dash level files. The player's HUD progress and measured movement " +
                "speed move each hazard cue toward the marker. It does not replay a bot input file."
        );
        description.setTextSize(14);
        description.setTextColor(0xFF58677D);
        description.setPadding(0, dp(8), 0, dp(18));
        layout.addView(description);

        TextView levelTitle = new TextView(this);
        levelTitle.setText("GEOMETRY DASH LEVEL");
        levelTitle.setTextSize(12);
        levelTitle.setTextColor(0xFF58677D);
        levelTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        levelTitle.setPadding(0, dp(20), 0, dp(4));
        layout.addView(levelTitle);

        levelSpinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item,
                OfficialLevelLibrary.getClassicLevelNames(this));
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        levelSpinner.setAdapter(adapter);
        int savedLevelId = preferences.getInt(KEY_RHYTHM_LEVEL_ID, 1);
        levelSpinner.setSelection(Math.max(0, Math.min(adapter.getCount() - 1, savedLevelId - 1)));
        levelSpinner.setOnItemSelectedListener(
                new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent,
                                               android.view.View view,
                                               int position, long id) {
                        int levelId = position + 1;
                        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                                .putInt(KEY_RHYTHM_LEVEL_ID, levelId)
                                .apply();
                        notifyOverlayProfileChanged();
                        if (ScreenCaptureService.PROFILE_GEOMETRY_DASH.equals(selectedProfile)
                                && getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                                .getBoolean("active", false)) {
                            startOverlayServiceIfAllowed();
                        }
                    }

                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) { }
                });
        layout.addView(levelSpinner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        TextView levelInfo = new TextView(this);
        levelInfo.setText(
                "Overlay Studio reads the 21 official Lite level maps from the installed game. " +
                "Screen sharing is enabled only after the real obstacle coordinates are available."
        );
        levelInfo.setTextSize(12);
        levelInfo.setTextColor(0xFF58677D);
        layout.addView(levelInfo);

        mapActionButton = new Button(this);
        mapActionButton.setText("Loading official level maps...");
        mapActionButton.setEnabled(false);
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        startParams.topMargin = dp(20);
        layout.addView(mapActionButton, startParams);
        mapActionButton.setOnClickListener(v -> {
            if (levelPatternsReady) {
                startScreenSharing();
            } else {
                loadOfficialLevelMaps();
            }
        });

        Button stopButton = new Button(this);
        stopButton.setText("Stop screen analysis");
        layout.addView(stopButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        stopButton.setOnClickListener(v -> {
            stopService(new Intent(this, ScreenCaptureService.class));
            updateStatus("Screen analysis stopped. The floating rhythm bar is hidden.");
        });

        statusText = new TextView(this);
        statusText.setTextSize(14);
        statusText.setTextColor(0xFF187447);
        statusText.setPadding(0, dp(18), 0, dp(12));
        layout.addView(statusText);

        TextView privacy = new TextView(this);
        privacy.setText(
                "HOW IT WORKS\n" +
                "1. Tap Start screen sharing.\n" +
                "2. Approve Android's screen-sharing prompt.\n" +
                "3. Open Geometry Dash Lite manually after sharing starts.\n\n" +
                "Android requires screen-sharing approval for each new capture session. " +
                "Screen pixels are analysed locally and are not saved or uploaded. " +
                "Spike cues are calculated from the official map and a live speed estimate. " +
                "The initial jump lead still needs real-game calibration, especially around mode changes."
        );
        privacy.setTextSize(13);
        privacy.setTextColor(0xFF58677D);
        privacy.setPadding(dp(12), dp(12), dp(12), dp(12));
        privacy.setBackgroundColor(0xFFE8EDF5);
        layout.addView(privacy);

        setContentView(scroll);
        loadOfficialLevelMaps();
    }

    private void loadOfficialLevelMaps() {
        if (loadingLevelMaps) return;

        loadingLevelMaps = true;
        levelPatternsReady = false;
        levelPatternError = "Official level maps are still loading. Wait for the import to finish.";
        if (mapActionButton != null) {
            mapActionButton.setEnabled(false);
            mapActionButton.setText("Loading official level maps...");
        }
        updateStatus("Reading the official Geometry Dash Lite obstacle maps...");

        Thread importer = new Thread(() -> {
            boolean ready = false;
            String status;
            try {
                OfficialLevelLibrary.ImportResult importResult = null;
                if (!hasCompleteOfficialLevelMaps()) {
                    importResult = OfficialLevelLibrary.importFromInstalledGame(this);
                }
                ready = hasCompleteOfficialLevelMaps();

                if (ready) {
                    status = "Actual obstacle coordinates loaded for all 21 official Lite levels. " +
                            "The rhythm bar follows the selected map, player progress and speed.";
                } else if (importResult != null) {
                    status = "Could not load the official level maps: " + importResult.message;
                } else {
                    status = "The official Geometry Dash level maps are incomplete or unreadable.";
                }
            } catch (Exception error) {
                String detail = error.getMessage();
                if (detail == null || detail.trim().isEmpty()) {
                    detail = error.getClass().getSimpleName();
                }
                status = "Could not read the official Geometry Dash level maps: " + detail;
            }

            final boolean mapsReady = ready;
            final String finalStatus = status;
            runOnUiThread(() -> {
                loadingLevelMaps = false;
                levelPatternsReady = mapsReady;
                if (mapsReady) {
                    applyLevelSpinnerCount(OfficialLevelLibrary.LITE_CLASSIC_LEVEL_COUNT);
                    levelPatternError = "";
                } else {
                    levelPatternError = finalStatus;
                }
                if (mapActionButton != null) {
                    mapActionButton.setEnabled(true);
                    mapActionButton.setText(mapsReady
                            ? "Start screen sharing" : "Retry official map import");
                }
                updateStatus(finalStatus);
            });
        }, "GeometryDashLevelMapImport");
        importer.setDaemon(true);
        importer.start();
    }

    private boolean hasCompleteOfficialLevelMaps() {
        OfficialLevelLibrary.Summary summary = OfficialLevelLibrary.getSummary(this);
        if (summary == null || summary.levelsImported < OfficialLevelLibrary.LITE_CLASSIC_LEVEL_COUNT
                || summary.hazards <= 0) {
            return false;
        }
        for (int levelId = 1; levelId <= OfficialLevelLibrary.LITE_CLASSIC_LEVEL_COUNT; levelId++) {
            float[] bounds = OfficialLevelLibrary.getLevelXBounds(this, levelId);
            JSONArray events = OfficialLevelLibrary.getLevelEventSequence(this, levelId);
            if (bounds == null || bounds.length < 2 || bounds[1] <= bounds[0]
                    || events == null || events.length() == 0) {
                return false;
            }
        }
        return true;
    }

    private void applyLevelSpinnerCount(int count) {
        if (levelSpinner == null || count < 1) return;
        String[] names = OfficialLevelLibrary.getClassicLevelNames(count);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        int savedLevelId = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getInt(KEY_RHYTHM_LEVEL_ID, 1);
        int safeLevelId = Math.max(1, Math.min(count, savedLevelId));
        if (safeLevelId != savedLevelId) {
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putInt(KEY_RHYTHM_LEVEL_ID, safeLevelId).apply();
        }
        levelSpinner.setAdapter(adapter);
        levelSpinner.setSelection(safeLevelId - 1);
    }

    private void startScreenSharing() {
        if (!levelPatternsReady) {
            String message = loadingLevelMaps
                    ? "Official level maps are still loading. Please wait."
                    : "Official level maps are not ready. Tap Retry official map import.";
            updateStatus(message);
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            return;
        }
        selectedProfile = ScreenCaptureService.PROFILE_GEOMETRY_DASH;

        android.content.SharedPreferences preferences =
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        preferences.edit().putString(KEY_PROFILE, selectedProfile).apply();

        if (!Settings.canDrawOverlays(this)) {
            updateStatus("Overlay permission is OFF for this installed app. Opening Android settings.");
            Toast.makeText(this,
                    "Enable Display over other apps for this version of Overlay Studio, then tap Start again.",
                    Toast.LENGTH_LONG).show();
            Intent permissionIntent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:" + getPackageName()));
            startActivity(permissionIntent);
            return;
        }

        boolean captureActive = preferences.getBoolean("active", false);
        if (captureActive) {
            startOverlayServiceIfAllowed();
            updateStatus("Screen sharing is already active. Open Geometry Dash Lite manually.");
            return;
        }
        launchGameAfterCapture = false;
        requestScreenCapture();
    }

    private void requestScreenCapture() {
        MediaProjectionManager manager =
                (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        if (manager == null) {
            launchGameAfterCapture = false;
            Toast.makeText(this, "Android screen capture is unavailable.", Toast.LENGTH_LONG).show();
            return;
        }

        Intent captureIntent = manager.createScreenCaptureIntent();
        startActivityForResult(captureIntent, REQUEST_SCREEN_CAPTURE);
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_SCREEN_CAPTURE) return;

        if (resultCode != RESULT_OK || data == null) {
            launchGameAfterCapture = false;
            Toast.makeText(this, "Screen sharing was not started.", Toast.LENGTH_SHORT).show();
            updateStatus("Capture permission not granted.");
            return;
        }

        Intent serviceIntent = new Intent(this, ScreenCaptureService.class);
        serviceIntent.putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode);
        serviceIntent.putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data);
        serviceIntent.putExtra(ScreenCaptureService.EXTRA_PROFILE, selectedProfile);

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }
            launchGameAfterCapture = false;
            updateStatus("Starting screen analysis...");
            waitForCaptureAndShowOverlay(0);
        } catch (RuntimeException error) {
            launchGameAfterCapture = false;
            Toast.makeText(this, "Could not start screen capture: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void waitForCaptureAndShowOverlay(int attempt) {
        android.content.SharedPreferences preferences =
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        if (preferences.getBoolean("active", false)) {
            startOverlayServiceIfAllowed();
            updateStatus("Screen analysis active. Open Geometry Dash Lite manually.");
            return;
        }

        if (attempt >= 30) {
            updateStatus("Screen capture did not become active. Try starting screen sharing again.");
            return;
        }

        new Handler(Looper.getMainLooper()).postDelayed(
                () -> waitForCaptureAndShowOverlay(attempt + 1), 150L);
    }

    private void launchGeometryDash() {
        String gamePackage = OfficialLevelLibrary.getInstalledGamePackage(this);
        Intent launchIntent = gamePackage == null ? null
                : getPackageManager().getLaunchIntentForPackage(gamePackage);
        if (launchIntent == null) {
            updateStatus("Screen analysis is running. Open Geometry Dash manually; " +
                    "the floating bar will stay visible.");
            Toast.makeText(this,
                    "Could not open Geometry Dash automatically. The overlay is still active.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(launchIntent);
        } catch (RuntimeException error) {
            Toast.makeText(this,
                    "Open Geometry Dash manually. The floating bar is already active.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void startOverlayServiceIfAllowed() {
        android.content.SharedPreferences capturePreferences =
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        if (!ScreenCaptureService.PROFILE_GEOMETRY_DASH.equals(selectedProfile)
                || !levelPatternsReady
                || !capturePreferences.getBoolean("active", false)) {
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            updateStatus("Overlay permission is OFF for this version of Overlay Studio. " +
                    "Enable Display over other apps in Android settings.");
            return;
        }

        // The close button stores visible=false. Starting Geometry Dash must explicitly
        // restore visibility or a previously hidden bar will remain hidden forever.
        getSharedPreferences("overlay_studio_rhythm_bar", MODE_PRIVATE).edit()
                .putBoolean("visible", true)
                .apply();

        Intent overlayIntent = new Intent(this, OverlayService.class);
        overlayIntent.setAction(OverlayService.ACTION_SYNC_COMMANDS);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(overlayIntent);
            } else {
                startService(overlayIntent);
            }
            updateStatus("Floating rhythm bar requested. Open Geometry Dash Lite manually.");
        } catch (RuntimeException error) {
            updateStatus("Could not start the floating rhythm bar: "
                    + error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    private void notifyOverlayProfileChanged() {
        Intent changed = new Intent(OverlayService.ACTION_GEOMETRY_DASH_LEVEL_CHANGED);
        changed.setPackage(getPackageName());
        sendBroadcast(changed);
    }

    @Override
    protected void onResume() {
        super.onResume();
        android.content.SharedPreferences preferences =
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        if (statusText != null && levelPatternsReady) {
            int count = Math.min(OfficialLevelLibrary.getExpectedClassicLevelCount(this),
                    OfficialLevelLibrary.LITE_CLASSIC_LEVEL_COUNT);
            updateStatus("Actual obstacle maps are ready for all " + count
                    + " classic Lite levels. Spike cues follow the live player position.");
        }
        if (preferences.getBoolean("active", false)) {
            startOverlayServiceIfAllowed();
        }
    }

    private void updateStatus(String value) {
        if (statusText != null) statusText.setText(value);
    }
}
