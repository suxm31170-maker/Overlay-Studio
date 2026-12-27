package com.example.overlaystudio;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ArrayAdapter;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

public class ScreenAnalyzerActivity extends Activity {
    private static final int REQUEST_SCREEN_CAPTURE = 4102;
    private static final String PREFS_NAME = "overlay_studio_screen_capture";
    private static final String KEY_PROFILE = "selected_profile";
    private static final String EXTRA_PROFILE = ScreenCaptureService.EXTRA_PROFILE;

    private String selectedProfile = ScreenCaptureService.PROFILE_GEOMETRY_DASH;
    private TextView statusText;
    private TextView officialLevelsStatus;
    private Button importOfficialLevelsButton;
    private boolean officialImportInProgress = false;
    private RadioGroup profileGroup;
    private Spinner rhythmLevelSpinner;
    private SeekBar rhythmProgressSeekBar;
    private GeometryDashRhythmBarView rhythmBarView;
    private TextView rhythmProgressText;
    private float rhythmMinimumProgressX;
    private float rhythmMaximumProgressX;
    private static final int RHYTHM_SEEK_MAX = 1000;
    private static final float RHYTHM_WORLD_UNITS_PER_WIDTH = 360f;
    private static final String KEY_RHYTHM_LEVEL_ID = "geometry_dash_selected_level_id";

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
                "Choose Geometry Dash and a built-in level. Overlay Studio imports the official " +
                "level data and opens the floating rhythm bar automatically when overlay access " +
                "is allowed. Tap Start screen analysis and approve Android's screen-sharing prompt " +
                "to synchronize the bar with live gameplay. The toolbox stopwatch is separate."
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

        officialLevelsStatus = new TextView(this);
        officialLevelsStatus.setTextSize(13);
        officialLevelsStatus.setTextColor(0xFF58677D);
        layout.addView(officialLevelsStatus);
        updateOfficialLevelsStatus(officialLevelsStatus);

        importOfficialLevelsButton = new Button(this);
        importOfficialLevelsButton.setText("Import official levels from installed game");
        layout.addView(importOfficialLevelsButton);
        importOfficialLevelsButton.setOnClickListener(v -> importOfficialLevels(false));

        addRhythmPreview(layout);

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
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putString(KEY_PROFILE, selectedProfile)
                .apply();
        profileGroup.setOnCheckedChangeListener((group, checkedId) -> {
            selectedProfile = profileForId(checkedId);
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putString(KEY_PROFILE, selectedProfile)
                    .apply();
            if (ScreenCaptureService.PROFILE_GEOMETRY_DASH.equals(selectedProfile)) {
                startOverlayServiceIfAllowed();
            }
        });

        // Import the official library automatically on first use. A manual retry button
        // remains available in case Android cannot read the installed Geometry Dash package.
        if (!hasUsableStereoMadnessData()) {
            importOfficialLevels(true);
        } else {
            startOverlayServiceIfAllowed();
        }
    }


    private void addRhythmPreview(LinearLayout layout) {
        TextView sectionTitle = new TextView(this);
        sectionTitle.setText("GEOMETRY DASH RHYTHM BAR");
        sectionTitle.setTextSize(12);
        sectionTitle.setTextColor(0xFF58677D);
        sectionTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        sectionTitle.setPadding(0, dp(20), 0, dp(4));
        layout.addView(sectionTitle);

        TextView explanation = new TextView(this);
        explanation.setText(
                "Upcoming cues scroll from right to left toward the HIT line. " +
                "Before testing a classic level, pause the game, open the pause-menu settings, " +
                "and enable Show Progress Bar and Show Percentage. Show Time is for platformer levels. " +
                "The analyzer will try to read the visible progress bar; actual-device calibration is still required."
        );
        explanation.setTextSize(13);
        explanation.setTextColor(0xFF58677D);
        explanation.setPadding(0, 0, 0, dp(8));
        layout.addView(explanation);

        rhythmLevelSpinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item,
                OfficialLevelLibrary.getClassicLevelNames());
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        rhythmLevelSpinner.setAdapter(adapter);
        layout.addView(rhythmLevelSpinner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        rhythmBarView = new GeometryDashRhythmBarView(this);
        rhythmBarView.setWorldUnitsPerWidth(RHYTHM_WORLD_UNITS_PER_WIDTH);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(112));
        barParams.topMargin = dp(6);
        layout.addView(rhythmBarView, barParams);

        rhythmProgressText = new TextView(this);
        rhythmProgressText.setText("Import the official levels to populate this track.");
        rhythmProgressText.setTextSize(12);
        rhythmProgressText.setTextColor(0xFF58677D);
        rhythmProgressText.setPadding(0, dp(6), 0, 0);
        layout.addView(rhythmProgressText);

        rhythmProgressSeekBar = new SeekBar(this);
        rhythmProgressSeekBar.setMax(RHYTHM_SEEK_MAX);
        layout.addView(rhythmProgressSeekBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        rhythmLevelSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent,
                                       android.view.View view, int position, long id) {
                int levelId = position + 1;
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                        .putInt(KEY_RHYTHM_LEVEL_ID, levelId)
                        .apply();
                refreshRhythmPreview();

                // Keep an already-visible floating rhythm lane on the same official level.
                Intent levelChanged = new Intent(
                        OverlayService.ACTION_GEOMETRY_DASH_LEVEL_CHANGED);
                levelChanged.setPackage(getPackageName());
                sendBroadcast(levelChanged);
                startOverlayServiceIfAllowed();
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });

        rhythmProgressSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                updateRhythmProgress(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) { }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) { }
        });

        refreshRhythmPreview();
    }

    private void refreshRhythmPreview() {
        if (rhythmBarView == null || rhythmLevelSpinner == null) return;

        int levelId = rhythmLevelSpinner.getSelectedItemPosition() + 1;
        JSONArray events = OfficialLevelLibrary.getLevelEventSequence(this, levelId);
        rhythmBarView.setEvents(events);

        if (events.length() == 0) {
            rhythmBarView.setEmptyMessage(OfficialLevelLibrary.getSummary(this) == null
                    ? "Import official levels to preview the rhythm bar."
                    : "No guide cues were found for this level.");
            rhythmMinimumProgressX = 0f;
            rhythmMaximumProgressX = 1f;
            rhythmProgressSeekBar.setProgress(0);
            rhythmProgressSeekBar.setEnabled(false);
            rhythmProgressText.setText("No track data for "
                    + OfficialLevelLibrary.getClassicLevelName(levelId) + ".");
            return;
        }

        float firstX = Float.MAX_VALUE;
        float lastX = -Float.MAX_VALUE;
        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event == null) continue;
            double x = event.optDouble("x", Double.NaN);
            if (!Double.isFinite(x)) continue;
            firstX = Math.min(firstX, (float) x);
            lastX = Math.max(lastX, (float) x);
        }

        if (firstX == Float.MAX_VALUE || lastX == -Float.MAX_VALUE) {
            rhythmBarView.setEmptyMessage("The imported cue positions are not readable.");
            rhythmProgressSeekBar.setEnabled(false);
            rhythmProgressText.setText("Could not read cue positions.");
            return;
        }

        float[] levelBounds = OfficialLevelLibrary.getLevelXBounds(this, levelId);
        if (levelBounds != null) {
            rhythmMinimumProgressX = Math.min(0f, levelBounds[0]);
            rhythmMaximumProgressX = Math.max(lastX, levelBounds[1]);
        } else {
            rhythmMinimumProgressX = Math.max(0f, firstX - RHYTHM_WORLD_UNITS_PER_WIDTH);
            rhythmMaximumProgressX = lastX;
        }
        rhythmMaximumProgressX = Math.max(rhythmMaximumProgressX, rhythmMinimumProgressX + 1f);
        rhythmProgressSeekBar.setEnabled(true);
        rhythmProgressSeekBar.setProgress(0);
        updateRhythmProgress(0);
    }

    private void updateRhythmProgress(int seekProgress) {
        if (rhythmBarView == null || rhythmProgressText == null) return;
        float progressX = GeometryDashRhythmTrack.progressAt(
                seekProgress, RHYTHM_SEEK_MAX,
                rhythmMinimumProgressX, rhythmMaximumProgressX);
        rhythmBarView.setProgressX(progressX);
        rhythmProgressText.setText(String.format(
                java.util.Locale.getDefault(), "Track position: X = %.0f",
                progressX));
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

        startOverlayServiceIfAllowed();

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
        if (hasUsableStereoMadnessData()) {
            startOverlayServiceIfAllowed();
        }
    }

    private boolean hasUsableStereoMadnessData() {
        return OfficialLevelLibrary.getLevelEventSequence(this, 1).length() > 0
                && OfficialLevelLibrary.getLevelXBounds(this, 1) != null;
    }

    private void importOfficialLevels(boolean automatic) {
        if (officialImportInProgress) return;
        officialImportInProgress = true;
        if (importOfficialLevelsButton != null) {
            importOfficialLevelsButton.setEnabled(false);
            importOfficialLevelsButton.setText("Importing official levels...");
        }
        if (officialLevelsStatus != null) {
            officialLevelsStatus.setText(automatic
                    ? "First-time setup: importing official Geometry Dash levels..."
                    : "Importing official Geometry Dash levels...");
            officialLevelsStatus.setTextColor(0xFF58677D);
        }

        new Thread(() -> {
            OfficialLevelLibrary.ImportResult result =
                    OfficialLevelLibrary.importFromInstalledGame(getApplicationContext());
            runOnUiThread(() -> {
                officialImportInProgress = false;
                if (isFinishing() || isDestroyed()) return;
                if (importOfficialLevelsButton != null) {
                    importOfficialLevelsButton.setEnabled(true);
                    importOfficialLevelsButton.setText("Import official levels from installed game");
                }

                OfficialLevelLibrary.Summary summary =
                        result.success ? OfficialLevelLibrary.getSummary(this) : null;
                if (officialLevelsStatus != null) {
                    officialLevelsStatus.setText(summary != null
                            ? summary.toDisplayString() : result.message);
                    officialLevelsStatus.setTextColor(result.success
                            ? 0xFF187447 : 0xFF9B3A32);
                }
                if (result.success) {
                    refreshRhythmPreview();
                    if (Settings.canDrawOverlays(this)
                            && ScreenCaptureService.PROFILE_GEOMETRY_DASH.equals(selectedProfile)) {
                        startOverlayServiceIfAllowed();
                        updateStatus("Official levels loaded. Floating rhythm bar is ready; " +
                                "tap Start screen analysis to synchronize it with gameplay.");
                    } else if (!Settings.canDrawOverlays(this)) {
                        updateStatus("Official levels loaded. Enable Display over other apps " +
                                "to show the floating rhythm bar.");
                    }
                } else {
                    updateStatus("Official level import failed: " + result.message);
                }
            });
        }, "OfficialLevelImport").start();
    }

    private void startOverlayServiceIfAllowed() {
        if (!ScreenCaptureService.PROFILE_GEOMETRY_DASH.equals(selectedProfile)
                || !Settings.canDrawOverlays(this)
                || !hasUsableStereoMadnessData()) {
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

    private void updateStatus(String value) {
        if (statusText != null) statusText.setText(value);
    }
}
