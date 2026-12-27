package com.example.overlaystudio;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.widget.Toast;

public class ScreenAnalyzerActivity extends Activity {
    private static final int REQUEST_SCREEN_CAPTURE = 4102;
    private static final String PREFS_NAME = "overlay_studio_screen_capture";
    private static final String KEY_PROFILE = "selected_profile";
    private static final String EXTRA_PROFILE = ScreenCaptureService.EXTRA_PROFILE;

    private String selectedProfile = ScreenCaptureService.PROFILE_GEOMETRY_DASH;
    private TextView statusText;
    private RadioGroup profileGroup;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        selectedProfile = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString(KEY_PROFILE, ScreenCaptureService.PROFILE_GEOMETRY_DASH);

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
                "Choose a game profile, then allow Android to share the screen with Overlay Studio. " +
                "The first version checks the live capture pipeline locally. Game-specific recognition " +
                "and advice will be added in later stages."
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

        TextView officialLevelsTitle = new TextView(this);
        officialLevelsTitle.setText("GEOMETRY DASH OFFICIAL LEVELS");
        officialLevelsTitle.setTextSize(12);
        officialLevelsTitle.setTextColor(0xFF58677D);
        officialLevelsTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        officialLevelsTitle.setPadding(0, dp(20), 0, dp(4));
        layout.addView(officialLevelsTitle);

        TextView officialLevelsStatus = new TextView(this);
        officialLevelsStatus.setTextSize(13);
        officialLevelsStatus.setTextColor(0xFF58677D);
        layout.addView(officialLevelsStatus);
        updateOfficialLevelsStatus(officialLevelsStatus);

        Button importOfficialLevelsButton = new Button(this);
        importOfficialLevelsButton.setText("Import official levels from installed game");
        layout.addView(importOfficialLevelsButton);
        importOfficialLevelsButton.setOnClickListener(v -> {
            importOfficialLevelsButton.setEnabled(false);
            importOfficialLevelsButton.setText("Importing official levels...");
            new Thread(() -> {
                OfficialLevelLibrary.ImportResult result =
                        OfficialLevelLibrary.importFromInstalledGame(this);
                runOnUiThread(() -> {
                    importOfficialLevelsButton.setEnabled(true);
                    importOfficialLevelsButton.setText("Import official levels from installed game");
                    OfficialLevelLibrary.Summary importedSummary =
                            result.success ? OfficialLevelLibrary.getSummary(this) : null;
                    officialLevelsStatus.setText(importedSummary != null
                            ? importedSummary.toDisplayString()
                            : result.message);
                    officialLevelsStatus.setTextColor(result.success
                            ? 0xFF187447 : 0xFF9B3A32);
                });
            }, "OfficialLevelImport").start();
        });

        Button startButton = new Button(this);
        startButton.setText("Start screen analysis");
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        startParams.topMargin = dp(18);
        layout.addView(startButton, startParams);
        startButton.setOnClickListener(v -> requestScreenCapture());

        Button stopButton = new Button(this);
        stopButton.setText("Stop screen analysis");
        layout.addView(stopButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        stopButton.setOnClickListener(v -> {
            stopService(new Intent(this, ScreenCaptureService.class));
            updateStatus("Stopping screen capture...");
        });

        statusText = new TextView(this);
        statusText.setTextSize(14);
        statusText.setTextColor(0xFF187447);
        statusText.setPadding(0, dp(18), 0, dp(12));
        layout.addView(statusText);

        TextView privacy = new TextView(this);
        privacy.setText(
                "PRIVACY\n" +
                "• Android shows a screen-sharing consent prompt for every capture session.\n" +
                "• Screen pixels are sampled in memory on this phone and are not saved or uploaded.\n" +
                "• No microphone or game audio is captured.\n" +
                "• A persistent Android notification remains visible while capture is active.\n" +
                "• Stop capture here or from the notification."
        );
        privacy.setTextSize(13);
        privacy.setTextColor(0xFF58677D);
        privacy.setPadding(dp(12), dp(12), dp(12), dp(12));
        privacy.setBackgroundColor(0xFFE8EDF5);
        layout.addView(privacy);

        setContentView(scroll);

        int selectedId = profileId(selectedProfile);
        if (selectedId != -1) profileGroup.check(selectedId);
        profileGroup.setOnCheckedChangeListener((group, checkedId) -> {
            selectedProfile = profileForId(checkedId);
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putString(KEY_PROFILE, selectedProfile)
                    .apply();
        });
    }

    private void updateOfficialLevelsStatus(TextView target) {
        OfficialLevelLibrary.Summary summary = OfficialLevelLibrary.getSummary(this);
        target.setText(summary == null
                ? "Not imported yet. Overlay Studio will try to read the installed game package."
                : summary.toDisplayString());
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

    private void requestScreenCapture() {
        MediaProjectionManager manager =
                (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        if (manager == null) {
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
            Toast.makeText(this, "Screen sharing was not started.", Toast.LENGTH_SHORT).show();
            updateStatus("Capture permission not granted.");
            return;
        }

        if (Settings.canDrawOverlays(this)) {
            Intent overlayIntent = new Intent(this, OverlayService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(overlayIntent);
            } else {
                startService(overlayIntent);
            }
        }

        Intent serviceIntent = new Intent(this, ScreenCaptureService.class);
        serviceIntent.putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode);
        serviceIntent.putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data);
        serviceIntent.putExtra(EXTRA_PROFILE, selectedProfile);

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }
            updateStatus("Starting local screen analysis for " + selectedProfile + "...");
        } catch (RuntimeException error) {
            Toast.makeText(this, "Could not start screen capture: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (statusText != null) {
            String lastStatus = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .getString("last_status", "Not running");
            updateStatus(lastStatus);
        }
    }

    private void updateStatus(String value) {
        if (statusText != null) statusText.setText(value);
    }
}
