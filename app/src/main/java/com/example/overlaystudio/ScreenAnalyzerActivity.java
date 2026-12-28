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
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

public class ScreenAnalyzerActivity extends Activity {
    private static final int REQUEST_SCREEN_CAPTURE = 4102;
    private static final String PREFS_NAME = "overlay_studio_screen_capture";
    private static final String KEY_PROFILE = "selected_profile";
    private static final String KEY_RHYTHM_LEVEL_ID = "geometry_dash_selected_level_id";

    private String selectedProfile = ScreenCaptureService.PROFILE_GEOMETRY_DASH;
    private TextView statusText;
    private RadioGroup profileGroup;
    private Spinner levelSpinner;
    private boolean launchGameAfterCapture;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        android.content.SharedPreferences preferences =
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        selectedProfile = preferences.getString(
                KEY_PROFILE, ScreenCaptureService.PROFILE_GEOMETRY_DASH);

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
                "Geometry Dash uses live screen analysis. No level import is required. " +
                "The floating rhythm bar appears over the game and updates from obstacles " +
                "detected on your screen."
        );
        description.setTextSize(14);
        description.setTextColor(0xFF58677D);
        description.setPadding(0, dp(8), 0, dp(18));
        layout.addView(description);

        TextView profileTitle = new TextView(this);
        profileTitle.setText("SELECT GAME PROFILE");
        profileTitle.setTextSize(12);
        profileTitle.setTextColor(0xFF58677D);
        profileTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        layout.addView(profileTitle);

        profileGroup = new RadioGroup(this);
        profileGroup.setOrientation(RadioGroup.VERTICAL);
        addProfile(profileGroup, "Geometry Dash", ScreenCaptureService.PROFILE_GEOMETRY_DASH);
        addProfile(profileGroup, "Brawl Stars", ScreenCaptureService.PROFILE_BRAWL_STARS);
        addProfile(profileGroup, "Wild Rift", ScreenCaptureService.PROFILE_WILD_RIFT);
        addProfile(profileGroup, "General screen analysis", ScreenCaptureService.PROFILE_GENERAL);
        layout.addView(profileGroup);

        int selectedId = profileId(selectedProfile);
        if (selectedId != -1) profileGroup.check(selectedId);
        preferences.edit().putString(KEY_PROFILE, selectedProfile).apply();
        profileGroup.setOnCheckedChangeListener((group, checkedId) -> {
            selectedProfile = profileForId(checkedId);
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putString(KEY_PROFILE, selectedProfile)
                    .apply();
            notifyOverlayProfileChanged();
            if (ScreenCaptureService.PROFILE_GEOMETRY_DASH.equals(selectedProfile)) {
                startOverlayServiceIfAllowed();
            }
        });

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
                OfficialLevelLibrary.getClassicLevelNames());
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        levelSpinner.setAdapter(adapter);
        int savedLevelId = preferences.getInt(KEY_RHYTHM_LEVEL_ID, 1);
        levelSpinner.setSelection(Math.max(0, Math.min(21, savedLevelId - 1)));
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
                        if (ScreenCaptureService.PROFILE_GEOMETRY_DASH.equals(selectedProfile)) {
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
                "The selected name labels the floating bar. Obstacle cues are detected " +
                "from the live game screen, not loaded from a level map."
        );
        levelInfo.setTextSize(12);
        levelInfo.setTextColor(0xFF58677D);
        layout.addView(levelInfo);

        Button startButton = new Button(this);
        startButton.setText("Start + open Geometry Dash");
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        startParams.topMargin = dp(20);
        layout.addView(startButton, startParams);
        startButton.setOnClickListener(v -> startAndOpenGeometryDash());

        Button stopButton = new Button(this);
        stopButton.setText("Stop screen analysis");
        layout.addView(stopButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        stopButton.setOnClickListener(v -> {
            stopService(new Intent(this, ScreenCaptureService.class));
            updateStatus("Screen analysis stopped. The floating bar can remain visible.");
        });

        statusText = new TextView(this);
        statusText.setTextSize(14);
        statusText.setTextColor(0xFF187447);
        statusText.setPadding(0, dp(18), 0, dp(12));
        layout.addView(statusText);

        TextView privacy = new TextView(this);
        privacy.setText(
                "HOW IT WORKS\n" +
                "1. Tap Start + open Geometry Dash.\n" +
                "2. Approve Android's screen-sharing prompt.\n" +
                "3. Geometry Dash opens with the floating rhythm bar already visible.\n\n" +
                "Android requires screen-sharing approval for each new capture session. " +
                "The app analyses screen pixels locally; it does not save or upload screenshots. " +
                "Obstacle recognition is experimental and may miss objects or show false cues."
        );
        privacy.setTextSize(13);
        privacy.setTextColor(0xFF58677D);
        privacy.setPadding(dp(12), dp(12), dp(12), dp(12));
        privacy.setBackgroundColor(0xFFE8EDF5);
        layout.addView(privacy);

        setContentView(scroll);
    }

    private void startAndOpenGeometryDash() {
        selectedProfile = ScreenCaptureService.PROFILE_GEOMETRY_DASH;
        profileGroup.check(profileId(selectedProfile));

        android.content.SharedPreferences preferences =
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        preferences.edit().putString(KEY_PROFILE, selectedProfile).apply();

        if (!Settings.canDrawOverlays(this)) {
            updateStatus("Enable Display over other apps first, then try again.");
            Toast.makeText(this,
                    "Allow Overlay Studio to display over other apps before starting.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        boolean captureActive = preferences.getBoolean("active", false);
        if (captureActive) {
            startOverlayServiceIfAllowed();
            launchGeometryDash();
            return;
        }

        launchGameAfterCapture = true;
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

        startOverlayServiceIfAllowed();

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
            updateStatus("Starting live Geometry Dash analysis...");
            if (launchGameAfterCapture) {
                launchGameAfterCapture = false;
                new Handler(Looper.getMainLooper()).postDelayed(
                        this::launchGeometryDash, 700L);
            }
        } catch (RuntimeException error) {
            launchGameAfterCapture = false;
            Toast.makeText(this, "Could not start screen capture: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void launchGeometryDash() {
        Intent launchIntent = getPackageManager().getLaunchIntentForPackage(
                OfficialLevelLibrary.GAME_PACKAGE);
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
        if (!ScreenCaptureService.PROFILE_GEOMETRY_DASH.equals(selectedProfile)
                || !Settings.canDrawOverlays(this)) {
            return;
        }

        Intent overlayIntent = new Intent(this, OverlayService.class);
        overlayIntent.setAction(OverlayService.ACTION_SYNC_COMMANDS);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(overlayIntent);
            } else {
                startService(overlayIntent);
            }
        } catch (RuntimeException error) {
            updateStatus("Could not start the floating rhythm bar: " + error.getMessage());
        }
    }

    private void notifyOverlayProfileChanged() {
        Intent changed = new Intent(OverlayService.ACTION_GEOMETRY_DASH_LEVEL_CHANGED);
        changed.setPackage(getPackageName());
        sendBroadcast(changed);
    }

    private void addProfile(RadioGroup group, String title, String profile) {
        RadioButton button = new RadioButton(this);
        button.setId(profileId(profile));
        button.setText(title);
        button.setTextSize(15);
        button.setTag(profile);
        group.addView(button);
    }

    private int profileId(String profile) {
        if (ScreenCaptureService.PROFILE_GEOMETRY_DASH.equals(profile)) return 1;
        if (ScreenCaptureService.PROFILE_BRAWL_STARS.equals(profile)) return 2;
        if (ScreenCaptureService.PROFILE_WILD_RIFT.equals(profile)) return 3;
        if (ScreenCaptureService.PROFILE_GENERAL.equals(profile)) return 4;
        return -1;
    }

    private String profileForId(int id) {
        if (id == 2) return ScreenCaptureService.PROFILE_BRAWL_STARS;
        if (id == 3) return ScreenCaptureService.PROFILE_WILD_RIFT;
        if (id == 4) return ScreenCaptureService.PROFILE_GENERAL;
        return ScreenCaptureService.PROFILE_GEOMETRY_DASH;
    }

    @Override
    protected void onResume() {
        super.onResume();
        android.content.SharedPreferences preferences =
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        if (statusText != null) {
            updateStatus(preferences.getString("last_status", "Ready. Choose a level and start."));
        }
        startOverlayServiceIfAllowed();
    }

    private void updateStatus(String value) {
        if (statusText != null) statusText.setText(value);
    }
}
