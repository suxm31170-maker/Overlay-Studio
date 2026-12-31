package com.example.overlaystudio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.graphics.Bitmap;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;
import android.widget.Toast;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public class ScreenCaptureService extends Service {
    public static final String ACTION_STOP = "com.example.overlaystudio.STOP_SCREEN_CAPTURE";
    public static final String EXTRA_RESULT_CODE = "screen_result_code";
    public static final String EXTRA_RESULT_DATA = "screen_result_data";
    public static final String EXTRA_PROFILE = "screen_profile";

    public static final String PROFILE_GEOMETRY_DASH = "Geometry Dash";
    public static final String PROFILE_BRAWL_STARS = "Brawl Stars";
    public static final String PROFILE_WILD_RIFT = "Wild Rift";
    public static final String PROFILE_GENERAL = "General";

    private static final String CHANNEL_ID = "overlay_studio_screen_capture";
    private static final int NOTIFICATION_ID = 2;
    private static final int GEOMETRY_DASH_SAMPLE_WIDTH = 320;
    private static final int WILD_RIFT_SAMPLE_WIDTH = 192;
    private static final int BRAWL_STARS_SAMPLE_WIDTH = 160;
    private static final int GENERAL_SAMPLE_WIDTH = 128;
    private static final long GEOMETRY_DASH_FRAME_INTERVAL_MS = 100L;
    private static final long PERCENTAGE_OCR_INTERVAL_MS = 250L;
    private static final long PERCENTAGE_OCR_STALE_MS = 1800L;
    private static final int PERCENTAGE_OCR_MAX_WIDTH = 1280;
    private static final long DEFAULT_FRAME_INTERVAL_MS = 250L;

    // Shared with the Activity and OverlayService. Unlike SharedPreferences, this
    // resets automatically if Android kills the app process.
    private static volatile boolean captureRunning;

    public static boolean isCaptureRunning() {
        return captureRunning;
    }

    private MediaProjection projection;
    private MediaProjection.Callback projectionCallback;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;
    private HandlerThread frameThread;
    private Handler frameHandler;
    private DisplayManager displayManager;
    private DisplayManager.DisplayListener displayListener;

    private String profile = PROFILE_GEOMETRY_DASH;
    private int screenWidth;
    private int screenHeight;
    private int densityDpi;
    private long lastProcessedAt;
    private long lastStatusAt;
    private int framesInInterval;
    private int framesPerSecond;
    private ScreenFrameAnalyzer.Metrics latestMetrics;
    private final GeometryDashScrollTracker scrollTracker = new GeometryDashScrollTracker();
    private final GeometryDashRunStartDetector runStartDetector =
            new GeometryDashRunStartDetector();
    private long lastSceneMotionAt;
    private long lastSceneMotionPersistedAt;
    private String latestScrollSummary = "scroll tracking: waiting for frames";
    private float latestProgressPercent = -1f;
    private long latestProgressUpdatedAt;
    private float latestProgressSamplePercent = -1f;
    private long latestProgressSampleAt;
    private String latestProgressSummary = "HUD progress: waiting for scan";
    private TextRecognizer percentageTextRecognizer;
    private final AtomicBoolean percentageOcrInFlight = new AtomicBoolean(false);
    private long lastPercentageOcrAt;
    private volatile float latestNumericProgressPercent = -1f;
    private volatile long latestNumericProgressAt;
    private float latestHudBarProgressPercent = -1f;
    private long latestHudBarAtMs;
    private final GeometryDashProgressStabilizer progressStabilizer =
            new GeometryDashProgressStabilizer();
    private GeometryDashProgressTimeline planProgressTimeline;
    private long pendingTimelineRestartAt;
    private int pendingTimelineRestartPercent = -1;
    private int cachedPositionLevelId = -1;
    private float[] cachedPositionBounds;
    private float previousPositionSampleX = Float.NaN;
    private long previousPositionSampleAt;
    private float positionAnchorX = Float.NaN;
    private long positionAnchorAt;
    private float estimatedLevelSpeed =
            GeometryDashTiming.DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND;
    private float latestVisualProgressPercent = -1f;
    private long latestVisualProgressAt;
    private boolean hasVisualProgressAnchor;
    private long timelineRunStartAt;
    private float previousVisualProgressPercent = Float.NaN;
    private long previousVisualProgressAt;
    private boolean resourcesReleased = true;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopCapture(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (projection != null) {
            captureRunning = !resourcesReleased && virtualDisplay != null && imageReader != null;
            return START_NOT_STICKY;
        }
        captureRunning = false;
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
        Intent resultData = getResultData(intent);
        profile = intent.getStringExtra(EXTRA_PROFILE);
        if (profile == null) profile = PROFILE_GEOMETRY_DASH;

        if (resultData == null) {
            Toast.makeText(this, "Screen capture permission data is missing.",
                    Toast.LENGTH_LONG).show();
            stopSelf();
            return START_NOT_STICKY;
        }

        createNotificationChannel();
        startCaptureForeground();

        try {
            MediaProjectionManager manager =
                    (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            projection = manager.getMediaProjection(resultCode, resultData);
            if (projection == null) throw new IllegalStateException("Android did not create a capture session.");

            resourcesReleased = false;
            progressStabilizer.reset();
            pendingTimelineRestartAt = 0L;
            pendingTimelineRestartPercent = -1;
            resetRhythmPositionTracking();
            latestNumericProgressPercent = -1f;
            latestNumericProgressAt = 0L;
            latestHudBarProgressPercent = -1f;
            latestHudBarAtMs = 0L;
            latestVisualProgressPercent = -1f;
            latestVisualProgressAt = 0L;
            hasVisualProgressAnchor = false;
            previousVisualProgressPercent = Float.NaN;
            previousVisualProgressAt = 0L;
            latestProgressPercent = -1f;
            latestProgressUpdatedAt = 0L;
            latestProgressSamplePercent = -1f;
            latestProgressSampleAt = 0L;
            frameThread = new HandlerThread("OverlayStudioScreenAnalyzer");
            frameThread.start();
            frameHandler = new Handler(frameThread.getLooper());

            projectionCallback = new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    stopCapture(false);
                    stopSelf();
                }
            };
            projection.registerCallback(projectionCallback, frameHandler);

            displayManager = (DisplayManager) getSystemService(DISPLAY_SERVICE);
            displayListener = new DisplayManager.DisplayListener() {
                @Override
                public void onDisplayAdded(int displayId) { }

                @Override
                public void onDisplayRemoved(int displayId) {
                    if (displayId == Display.DEFAULT_DISPLAY) {
                        stopCapture(true);
                        stopSelf();
                    }
                }

                @Override
                public void onDisplayChanged(int displayId) {
                    if (displayId == Display.DEFAULT_DISPLAY) refreshCaptureSurface();
                }
            };
            displayManager.registerDisplayListener(displayListener, frameHandler);

            refreshCaptureSurface();
            if (virtualDisplay == null || imageReader == null) {
                throw new IllegalStateException("Android did not create the screen capture display.");
            }
            captureRunning = true;
            publishStatus("Capturing locally: " + profile + " • waiting for first frame");
        } catch (Exception error) {
            publishStatus("Screen analysis failed to start.");
            Toast.makeText(this, "Screen analysis error: " + safeMessage(error),
                    Toast.LENGTH_LONG).show();
            stopCapture(true);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private Intent getResultData(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) {
            return intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent.class);
        }
        //noinspection deprecation
        return intent.getParcelableExtra(EXTRA_RESULT_DATA);
    }

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "Overlay Studio Screen Analyzer",
                NotificationManager.IMPORTANCE_LOW);
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(channel);
    }

    private Notification buildNotification(String message) {
        Intent stopIntent = new Intent(this, ScreenCaptureService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPendingIntent = PendingIntent.getService(
                this, 4103, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Overlay Studio is sharing your screen")
                .setContentText(message)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_media_pause, "Stop", stopPendingIntent).build())
                .build();
    }

    private void startCaptureForeground() {
        Notification notification = buildNotification("Starting local analysis...");
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void refreshCaptureSurface() {
        if (projection == null || resourcesReleased || frameHandler == null) return;

        Display display = ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay();
        DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);

        int newWidth = Math.max(1, metrics.widthPixels);
        int newHeight = Math.max(1, metrics.heightPixels);
        int newDensity = Math.max(1, metrics.densityDpi);

        if (virtualDisplay != null
                && newWidth == screenWidth
                && newHeight == screenHeight
                && newDensity == densityDpi) {
            return;
        }

        ImageReader newReader = ImageReader.newInstance(
                newWidth, newHeight, PixelFormat.RGBA_8888, 2);
        newReader.setOnImageAvailableListener(this::processLatestImage, frameHandler);

        try {
            if (virtualDisplay == null) {
                virtualDisplay = projection.createVirtualDisplay(
                        "OverlayStudioScreenCapture",
                        newWidth,
                        newHeight,
                        newDensity,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        newReader.getSurface(),
                        null,
                        frameHandler);
            } else {
                virtualDisplay.resize(newWidth, newHeight, newDensity);
                virtualDisplay.setSurface(newReader.getSurface());
            }

            ImageReader oldReader = imageReader;
            imageReader = newReader;
            screenWidth = newWidth;
            screenHeight = newHeight;
            densityDpi = newDensity;
            if (oldReader != null) oldReader.close();
        } catch (Exception error) {
            newReader.close();
            throw error;
        }
    }

    private void processLatestImage(ImageReader reader) {
        Image image = null;
        try {
            image = reader.acquireLatestImage();
            if (image == null || resourcesReleased) return;

            long now = SystemClock.elapsedRealtime();
            if (now - lastProcessedAt < getMinimumFrameIntervalMs()) return;
            lastProcessedAt = now;

            int sampleWidth = getSampleWidth();
            int sampleHeight = Math.max(24, Math.round(sampleWidth
                    * (image.getHeight() / (float) image.getWidth())));
            int[] pixels = copySample(image, sampleWidth, sampleHeight);
            latestMetrics = ScreenFrameAnalyzer.analyze(pixels, sampleWidth, sampleHeight);
            if (PROFILE_GEOMETRY_DASH.equals(profile)) {
                GeometryDashScrollTracker.Result scroll =
                        scrollTracker.observe(pixels, sampleWidth, sampleHeight);
                latestScrollSummary = scroll.reliable
                        ? String.format(Locale.getDefault(), "screen scroll %+d px",
                                scrollTracker.getAccumulatedShiftPixels())
                        : "screen scroll: calibrating";

                // Scene movement corroborates fast OCR-based starts. If OCR cannot
                // read the HUD at all, a much longer same-direction camera scroll can
                // independently confirm gameplay without reacting to a short menu shift.
                int sceneShift = scroll.reliable ? scroll.shiftPixels : 0;
                if (sceneShift != 0) publishSceneMotionAt(now, now);
                long sceneStartAt = runStartDetector.observeSceneMotion(sceneShift, now);
                if (sceneStartAt > 0L) {
                    progressStabilizer.reset();
                    startRhythmPosition(sceneStartAt, sceneStartAt, 0f);
                    latestNumericProgressPercent = 0f;
                    latestNumericProgressAt = Math.max(1L, sceneStartAt);
                    publishSceneMotionAt(sceneStartAt, now);
                }

                GeometryDashProgressBarDetector.Result progressBar =
                        GeometryDashProgressBarDetector.detect(pixels, sampleWidth, sampleHeight);
                if (progressBar.found && progressBar.confidence >= 0.35f) {
                    latestHudBarProgressPercent = progressBar.progressPercent;
                    latestHudBarAtMs = now;
                    if (runStartDetector.hasStarted()) {
                        // The colour-fill estimate is an optional sub-percent
                        // refinement. Trust it only while it agrees with a fresh
                        // high-resolution OCR percentage reading; OCR remains the
                        // fallback when this detector cannot see the thin bar.
                        if (latestNumericProgressAt > 0L
                                && now >= latestNumericProgressAt
                                && now - latestNumericProgressAt <= PERCENTAGE_OCR_STALE_MS
                                && Math.abs(progressBar.progressPercent
                                        - latestNumericProgressPercent) <= 2.0f) {
                            updatePlanProgressTimeline(progressBar.progressPercent, now);
                        }
                        if (updateRhythmPositionFromVisual(now, progressBar.progressPercent)) {
                            latestVisualProgressPercent = progressBar.progressPercent;
                            latestVisualProgressAt = now;
                            publishSceneMotionAt(now, now);
                        }
                    }
                } else if (latestHudBarAtMs <= 0L || now - latestHudBarAtMs > 650L) {
                    latestHudBarProgressPercent = -1f;
                    latestHudBarAtMs = 0L;
                }
                updateProgressEstimate(now);
                maybeReadDisplayedPercentage(image, now);
            }
            framesInInterval++;

            if (now - lastStatusAt >= 1000L) {
                framesPerSecond = framesInInterval;
                framesInInterval = 0;
                lastStatusAt = now;
                publishMetrics();
            }
        } catch (Exception error) {
            publishStatus("Capture active, but frame analysis failed: " + safeMessage(error));
        } finally {
            if (image != null) image.close();
        }
    }

    private int getSampleWidth() {
        if (PROFILE_GEOMETRY_DASH.equals(profile)) return GEOMETRY_DASH_SAMPLE_WIDTH;
        if (PROFILE_WILD_RIFT.equals(profile)) return WILD_RIFT_SAMPLE_WIDTH;
        if (PROFILE_BRAWL_STARS.equals(profile)) return BRAWL_STARS_SAMPLE_WIDTH;
        return GENERAL_SAMPLE_WIDTH;
    }

    private long getMinimumFrameIntervalMs() {
        return PROFILE_GEOMETRY_DASH.equals(profile)
                ? GEOMETRY_DASH_FRAME_INTERVAL_MS
                : DEFAULT_FRAME_INTERVAL_MS;
    }

    /**
     * Reads only the upper-centre HUD region at near-native resolution.
     * The normal 320px analysis sample is too small for reliable OCR.
     */
    private Bitmap copyPercentageTextCrop(Image image) {
        if (image == null || image.getWidth() < 100 || image.getHeight() < 60) return null;

        int sourceWidth = image.getWidth();
        int sourceHeight = image.getHeight();
        // The percentage is in the top-centre HUD. Keep this crop tight so the
        // floating rhythm lane and unrelated game UI cannot confuse OCR.
        int left = Math.round(sourceWidth * 0.25f);
        int right = Math.round(sourceWidth * 0.75f);
        int top = 0;
        int bottom = Math.round(sourceHeight * 0.14f);
        int cropWidth = Math.max(1, right - left);
        int cropHeight = Math.max(1, bottom - top);

        float scale = Math.min(1f, PERCENTAGE_OCR_MAX_WIDTH / (float) cropWidth);
        int targetWidth = Math.max(1, Math.round(cropWidth * scale));
        int targetHeight = Math.max(1, Math.round(cropHeight * scale));
        int[] targetPixels = new int[targetWidth * targetHeight];

        Image.Plane[] planes = image.getPlanes();
        if (planes.length == 0) return null;
        Image.Plane plane = planes[0];
        ByteBuffer buffer = plane.getBuffer();
        int pixelStride = plane.getPixelStride();
        int rowStride = plane.getRowStride();
        int base = buffer.position();

        for (int y = 0; y < targetHeight; y++) {
            int sourceY = top + Math.min(cropHeight - 1,
                    (int) ((y + 0.5f) * cropHeight / targetHeight));
            for (int x = 0; x < targetWidth; x++) {
                int sourceX = left + Math.min(cropWidth - 1,
                        (int) ((x + 0.5f) * cropWidth / targetWidth));
                int offset = base + sourceY * rowStride + sourceX * pixelStride;
                int red = 0;
                int green = 0;
                int blue = 0;
                if (offset >= 0 && offset + 2 < buffer.limit()) {
                    red = buffer.get(offset) & 0xFF;
                    green = buffer.get(offset + 1) & 0xFF;
                    blue = buffer.get(offset + 2) & 0xFF;
                }
                targetPixels[y * targetWidth + x] =
                        0xFF000000 | (red << 16) | (green << 8) | blue;
            }
        }

        return Bitmap.createBitmap(targetPixels, targetWidth, targetHeight,
                Bitmap.Config.ARGB_8888);
    }

    private void maybeReadDisplayedPercentage(Image image, long now) {
        if (now - lastPercentageOcrAt < PERCENTAGE_OCR_INTERVAL_MS
                || !percentageOcrInFlight.compareAndSet(false, true)) {
            return;
        }
        lastPercentageOcrAt = now;

        Bitmap crop = null;
        try {
            crop = copyPercentageTextCrop(image);
            if (crop == null) {
                percentageOcrInFlight.set(false);
                return;
            }

            if (percentageTextRecognizer == null) {
                percentageTextRecognizer = TextRecognition.getClient(
                        TextRecognizerOptions.DEFAULT_OPTIONS);
            }

            final Bitmap ocrBitmap = crop;
            final long capturedAt = now;
            percentageTextRecognizer.process(InputImage.fromBitmap(ocrBitmap, 0))
                    .addOnSuccessListener(result -> {
                        int percent = GeometryDashPercentageReader.parseHudPercent(result.getText());
                        postPercentageOcrResult(percent, capturedAt);
                    })
                    .addOnFailureListener(error -> postPercentageOcrResult(-1, capturedAt))
                    .addOnCompleteListener(task -> {
                        if (!ocrBitmap.isRecycled()) ocrBitmap.recycle();
                    });
        } catch (Exception error) {
            percentageOcrInFlight.set(false);
            if (crop != null && !crop.isRecycled()) crop.recycle();
        }
    }

    private void postPercentageOcrResult(int percent, long frameCapturedAt) {
        Handler handler = frameHandler;
        if (handler == null) {
            percentageOcrInFlight.set(false);
            return;
        }
        handler.post(() -> {
            percentageOcrInFlight.set(false);
            if (resourcesReleased) return;

            long now = SystemClock.elapsedRealtime();
            // This OCR pass reads a dedicated crop of Geometry Dash's top-centre
            // progress HUD at near-native resolution. Its percentage is the primary
            // synchronization signal; the lower-resolution colour detector is optional.
            boolean gameplayHudConfirmed = percent >= 0 && percent <= 100;

            if (percent >= 0 && percent <= 100) {
                if (!runStartDetector.hasStarted()) {
                    // The level-list transition can move the scene and contain
                    // percentages. Neither is enough without a matching HUD bar.
                    long confirmedAt = runStartDetector.observe(
                            percent, frameCapturedAt, gameplayHudConfirmed);
                    if (confirmedAt > 0L) {
                        progressStabilizer.reset();
                        int initialPercent = progressStabilizer.observe(
                                percent, frameCapturedAt, PERCENTAGE_OCR_STALE_MS);
                        if (initialPercent >= 0) {
                            long acceptedAt = progressStabilizer.getLastAcceptedAt();
                            startRhythmPosition(acceptedAt, acceptedAt, initialPercent);
                            latestNumericProgressPercent = initialPercent;
                            latestNumericProgressAt = acceptedAt;
                            publishSceneMotionAt(acceptedAt, now);
                        }
                    }
                } else {
                    int previousStablePercent = latestNumericProgressPercent < 0f
                            ? -1 : Math.round(latestNumericProgressPercent);
                    boolean possibleRestart = previousStablePercent >= 1
                            && percent <= 2 && percent < previousStablePercent;

                    // The percentage is read from a dedicated top-centre HUD crop.
                    // A retry can be confirmed by near-zero readings even if the
                    // optional fractional progress-fill detector temporarily misses.
                    if (gameplayHudConfirmed || possibleRestart) {
                        int stablePercent = progressStabilizer.observe(
                                percent, frameCapturedAt, PERCENTAGE_OCR_STALE_MS);
                        if (stablePercent >= 0) {
                            long acceptedAt = progressStabilizer.getLastAcceptedAt();
                            publishRunProgress(stablePercent, acceptedAt);
                            boolean confirmedRestart = progressStabilizer.wasLastObservationReset();
                            if (confirmedRestart || (previousStablePercent >= 0
                                    && stablePercent < previousStablePercent)) {
                                long restartAt = acceptedAt;
                                startRhythmTimeline(restartAt, true);
                                startRhythmPosition(restartAt, acceptedAt, stablePercent);
                                pendingTimelineRestartAt = 0L;
                                pendingTimelineRestartPercent = -1;
                            } else if (stablePercent > previousStablePercent) {
                                updateRhythmPosition(acceptedAt, stablePercent);
                            }

                            if (stablePercent > previousStablePercent || confirmedRestart) {
                                publishSceneMotionAt(acceptedAt, now);
                            }
                            latestNumericProgressPercent = stablePercent;
                            latestNumericProgressAt = progressStabilizer.getLastAcceptedAt();
                        }
                    }
                }
            }

            updateProgressEstimate(now);
            publishMetrics();
        });
    }

    private void startRhythmPosition(long frameTimeMs, float progressPercent) {
        startRhythmPosition(frameTimeMs, frameTimeMs, progressPercent);
    }

    private void startRhythmPosition(long runStartAtMs, long positionAtMs,
                                     float progressPercent) {
        startRhythmTimeline(runStartAtMs, false);
        publishRunProgress(progressPercent, positionAtMs);
        startPlanProgressTimeline(progressPercent, positionAtMs);
        int levelId = getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE)
                .getInt("geometry_dash_selected_level_id", 1);
        cachedPositionLevelId = levelId;
        cachedPositionBounds = OfficialLevelLibrary.getLevelXBounds(this, levelId);
        if (!validPositionBounds(cachedPositionBounds)) return;

        float measuredX = GeometryDashRhythmTrack.progressXFromPercent(
                progressPercent, cachedPositionBounds[0], cachedPositionBounds[1]);
        if (!Float.isFinite(measuredX)) return;

        positionAnchorX = measuredX;
        positionAnchorAt = Math.max(1L, positionAtMs);
        previousPositionSampleX = measuredX;
        previousPositionSampleAt = positionAnchorAt;
        estimatedLevelSpeed = GeometryDashTiming.DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND;
        previousVisualProgressPercent = progressPercent;
        previousVisualProgressAt = positionAnchorAt;
        hasVisualProgressAnchor = true;
        latestVisualProgressAt = 0L;
        latestVisualProgressPercent = -1f;
        publishRhythmPosition();
    }

    /**
     * Uses the fractional HUD progress-bar fill when detectable. This provides
     * finer position updates than OCR's integer percentage, while OCR remains
     * the fallback and retry-confirmation signal.
     */
    private boolean updateRhythmPositionFromVisual(long frameTimeMs, float progressPercent) {
        int levelId = getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE)
                .getInt("geometry_dash_selected_level_id", 1);
        if (levelId != cachedPositionLevelId || !validPositionBounds(cachedPositionBounds)) {
            cachedPositionLevelId = levelId;
            cachedPositionBounds = OfficialLevelLibrary.getLevelXBounds(this, levelId);
            if (!validPositionBounds(cachedPositionBounds)) return false;
            hasVisualProgressAnchor = false;
        }

        float measuredX = GeometryDashRhythmTrack.progressXFromPercent(
                progressPercent, cachedPositionBounds[0], cachedPositionBounds[1]);
        if (!Float.isFinite(measuredX)) return false;

        if (!hasVisualProgressAnchor || !Float.isFinite(previousVisualProgressPercent)
                || previousVisualProgressAt <= 0L) {
            positionAnchorX = measuredX;
            positionAnchorAt = Math.max(1L, frameTimeMs);
            previousPositionSampleX = measuredX;
            previousPositionSampleAt = positionAnchorAt;
            previousVisualProgressPercent = progressPercent;
            previousVisualProgressAt = positionAnchorAt;
            estimatedLevelSpeed = GeometryDashTiming.DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND;
            hasVisualProgressAnchor = true;
            publishRhythmPosition();
            return true;
        }

        if (frameTimeMs <= previousVisualProgressAt
                || progressPercent <= previousVisualProgressPercent) {
            return false;
        }

        long sampleIntervalMs = frameTimeMs - previousVisualProgressAt;
        if (!GeometryDashTiming.isPlausibleProgressAdvance(
                previousVisualProgressPercent, progressPercent, sampleIntervalMs)
                || measuredX <= previousPositionSampleX) {
            return false;
        }

        float nextSpeed = GeometryDashTiming.estimateSpeed(
                previousPositionSampleX, measuredX, sampleIntervalMs,
                estimatedLevelSpeed);
        positionAnchorX = measuredX;
        positionAnchorAt = frameTimeMs;
        previousPositionSampleX = measuredX;
        previousPositionSampleAt = frameTimeMs;
        previousVisualProgressPercent = progressPercent;
        previousVisualProgressAt = frameTimeMs;
        estimatedLevelSpeed = nextSpeed;
        hasVisualProgressAnchor = true;
        publishRhythmPosition();
        return true;
    }

    private void updateRhythmPosition(long frameTimeMs, int progressPercent) {
        publishRunProgress(progressPercent, frameTimeMs);
        int levelId = getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE)
                .getInt("geometry_dash_selected_level_id", 1);
        if (levelId == 1) {
            updatePlanProgressTimeline(progressPercent, frameTimeMs);

            // Stereo Madness's bundled cue plan is already timestamped against
            // the full run. It must not fall through to map-coordinate setup,
            // which is optional for this plan and can re-anchor it on every OCR tick.
            if (planProgressTimeline != null && planProgressTimeline.isStarted()) return;
        } else {
            planProgressTimeline = null;
        }
        if (levelId != cachedPositionLevelId || !validPositionBounds(cachedPositionBounds)) {
            startRhythmPosition(frameTimeMs, progressPercent);
            return;
        }

        float measuredX = GeometryDashRhythmTrack.progressXFromPercent(
                progressPercent, cachedPositionBounds[0], cachedPositionBounds[1]);
        if (!Float.isFinite(measuredX) || !Float.isFinite(previousPositionSampleX)
                || previousPositionSampleAt <= 0L || frameTimeMs <= previousPositionSampleAt
                || measuredX <= previousPositionSampleX) {
            return;
        }

        long sampleIntervalMs = frameTimeMs - previousPositionSampleAt;
        if (sampleIntervalMs > 5000L) {
            // OCR was missing for too long. Re-anchor rather than extrapolating
            // through an unknown section of the level.
            positionAnchorX = measuredX;
            positionAnchorAt = frameTimeMs;
            estimatedLevelSpeed = GeometryDashTiming.DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND;
        } else if (sampleIntervalMs >= 150L) {
            float nextSpeed = GeometryDashTiming.estimateSpeed(
                    previousPositionSampleX, measuredX, sampleIntervalMs,
                    estimatedLevelSpeed);
            // Every accepted HUD reading is an absolute position. Use it as the
            // new anchor instead of preserving a stale estimate with a tiny clamp.
            positionAnchorX = measuredX;
            positionAnchorAt = frameTimeMs;
            estimatedLevelSpeed = nextSpeed;
        } else {
            return;
        }

        previousPositionSampleX = measuredX;
        previousPositionSampleAt = frameTimeMs;
        previousVisualProgressPercent = progressPercent;
        previousVisualProgressAt = frameTimeMs;
        hasVisualProgressAnchor = true;
        publishRhythmPosition();
    }

    private boolean validPositionBounds(float[] bounds) {
        return bounds != null && bounds.length >= 2
                && Float.isFinite(bounds[0]) && Float.isFinite(bounds[1])
                && bounds[1] > bounds[0];
    }

    private void publishSceneMotionAt(long motionAtMs, long nowMs) {
        if (motionAtMs > lastSceneMotionAt) {
            lastSceneMotionAt = motionAtMs;
        }
        if (lastSceneMotionPersistedAt > 0L
                && nowMs >= lastSceneMotionPersistedAt
                && nowMs - lastSceneMotionPersistedAt < 250L) {
            return;
        }
        lastSceneMotionPersistedAt = nowMs;
        getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE).edit()
                .putLong("geometry_dash_last_scene_motion_at", lastSceneMotionAt)
                .apply();
    }

    private void startRhythmTimeline(long detectedAtMs, boolean restart) {
        if (detectedAtMs <= 0L || (!restart && timelineRunStartAt > 0L)) return;

        timelineRunStartAt = GeometryDashPlaybackClock.startAt(detectedAtMs);
        getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE).edit()
                .putLong("geometry_dash_timeline_start_at", timelineRunStartAt)
                .apply();
    }

    private void publishRunProgress(float progressPercent, long sampleAtMs) {
        if (!Float.isFinite(progressPercent) || sampleAtMs <= 0L) return;
        float safePercent = Math.max(0f, Math.min(100f, progressPercent));
        getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE).edit()
                .putFloat("geometry_dash_play_progress_percent", safePercent)
                .putLong("geometry_dash_play_progress_at", sampleAtMs)
                .apply();
    }

    /**
     * Stereo Madness uses a timestamped reference schedule. Anchor that schedule
     * to observed HUD progress rather than letting a free-running wall clock
     * outrun the game. The optional fractional bar detector refines OCR only
     * while its estimate agrees with a fresh OCR sample.
     */
    private void startPlanProgressTimeline(float progressPercent, long sampleAtMs) {
        int levelId = getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE)
                .getInt("geometry_dash_selected_level_id", 1);
        if (levelId != 1) {
            planProgressTimeline = null;
            return;
        }
        if (sampleAtMs <= 0L) return;

        long durationMs = GeometryDashInputPlan.getPlanDurationMs(this, levelId);
        if (durationMs <= 0L) return;
        if (planProgressTimeline == null
                || planProgressTimeline.getDurationMs() != durationMs) {
            planProgressTimeline = new GeometryDashProgressTimeline(durationMs);
        }
        if (planProgressTimeline.start(progressPercent, sampleAtMs)) {
            publishPlanProgressTimeline();
        }
    }

    private void updatePlanProgressTimeline(float progressPercent, long sampleAtMs) {
        int levelId = getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE)
                .getInt("geometry_dash_selected_level_id", 1);
        if (levelId != 1) {
            planProgressTimeline = null;
            return;
        }
        if (planProgressTimeline == null || sampleAtMs <= 0L) return;
        if (planProgressTimeline.observe(progressPercent, sampleAtMs)) {
            publishPlanProgressTimeline();
        }
    }

    private void publishPlanProgressTimeline() {
        if (planProgressTimeline == null || !planProgressTimeline.isStarted()) return;
        getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE).edit()
                .putLong("geometry_dash_plan_timeline_elapsed_ms",
                        planProgressTimeline.getAnchorElapsedMs())
                .putLong("geometry_dash_plan_timeline_anchor_at_ms",
                        planProgressTimeline.getAnchorAtMs())
                .putFloat("geometry_dash_plan_timeline_rate",
                        planProgressTimeline.getPlaybackRate())
                .putFloat("geometry_dash_plan_timeline_correction_rate",
                        planProgressTimeline.getCorrectionRate())
                .putLong("geometry_dash_plan_timeline_correction_duration_ms",
                        planProgressTimeline.getCorrectionDurationMs())
                .putFloat("geometry_dash_plan_timeline_progress_percent",
                        planProgressTimeline.getLastProgressPercent())
                .apply();
    }

    private void publishRhythmPosition() {
        if (!Float.isFinite(positionAnchorX) || positionAnchorAt <= 0L) return;
        getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE).edit()
                .putFloat("geometry_dash_progress_anchor_x", positionAnchorX)
                .putLong("geometry_dash_progress_anchor_at", positionAnchorAt)
                .putFloat("geometry_dash_speed_units_per_second", estimatedLevelSpeed)
                .apply();
    }

    private void resetRhythmPositionTracking() {
        timelineRunStartAt = 0L;
        runStartDetector.reset();
        scrollTracker.reset();
        lastSceneMotionAt = 0L;
        lastSceneMotionPersistedAt = 0L;
        cachedPositionLevelId = -1;
        cachedPositionBounds = null;
        previousPositionSampleX = Float.NaN;
        previousPositionSampleAt = 0L;
        previousVisualProgressPercent = Float.NaN;
        previousVisualProgressAt = 0L;
        hasVisualProgressAnchor = false;
        latestHudBarProgressPercent = -1f;
        latestHudBarAtMs = 0L;
        latestVisualProgressPercent = -1f;
        latestVisualProgressAt = 0L;
        positionAnchorX = Float.NaN;
        positionAnchorAt = 0L;
        estimatedLevelSpeed = GeometryDashTiming.DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND;
        planProgressTimeline = null;
        getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE).edit()
                .putFloat("geometry_dash_progress_anchor_x", -1f)
                .putLong("geometry_dash_progress_anchor_at", 0L)
                .putFloat("geometry_dash_speed_units_per_second",
                        GeometryDashTiming.DEFAULT_NORMAL_SPEED_UNITS_PER_SECOND)
                .putLong("geometry_dash_timeline_start_at", 0L)
                .putFloat("geometry_dash_play_progress_percent", -1f)
                .putLong("geometry_dash_play_progress_at", 0L)
                .putLong("geometry_dash_plan_timeline_elapsed_ms", 0L)
                .putLong("geometry_dash_plan_timeline_anchor_at_ms", 0L)
                .putFloat("geometry_dash_plan_timeline_rate", 1f)
                .putFloat("geometry_dash_plan_timeline_correction_rate", 0f)
                .putLong("geometry_dash_plan_timeline_correction_duration_ms", 0L)
                .putFloat("geometry_dash_plan_timeline_progress_percent", -1f)
                .putLong("geometry_dash_last_scene_motion_at", 0L)
                .apply();
        lastSceneMotionPersistedAt = 0L;
    }

    private void updateProgressEstimate(long now) {
        boolean textIsFresh = latestNumericProgressPercent >= 0f
                && latestNumericProgressAt > 0L
                && now - latestNumericProgressAt <= PERCENTAGE_OCR_STALE_MS;

        if (!textIsFresh) {
            latestProgressPercent = -1f;
            latestProgressUpdatedAt = 0L;
            latestProgressSummary = "HUD percentage: waiting for a fresh reading";
            return;
        }

        float reading = latestNumericProgressPercent;
        latestProgressPercent = reading;
        latestProgressUpdatedAt = latestNumericProgressAt;

        // A separate timestamp changes only when the displayed percentage moves.
        // The overlay uses it to estimate speed, then interpolates between readings.
        if (latestProgressSamplePercent < 0f
                || Math.abs(reading - latestProgressSamplePercent) >= 0.5f) {
            latestProgressSamplePercent = reading;
            latestProgressSampleAt = latestNumericProgressAt;
        }

        latestProgressSummary = String.format(Locale.getDefault(),
                "HUD percentage %.0f%%", reading);
    }

    private int[] copySample(Image image, int targetWidth, int targetHeight) {
        Image.Plane[] planes = image.getPlanes();
        if (planes.length == 0) throw new IllegalStateException("Screen image has no pixel plane.");

        Image.Plane plane = planes[0];
        ByteBuffer buffer = plane.getBuffer();
        int pixelStride = plane.getPixelStride();
        int rowStride = plane.getRowStride();
        int base = buffer.position();
        int[] sample = new int[targetWidth * targetHeight];

        for (int y = 0; y < targetHeight; y++) {
            int sourceY = Math.min(image.getHeight() - 1,
                    (int) ((y + 0.5f) * image.getHeight() / targetHeight));
            for (int x = 0; x < targetWidth; x++) {
                int sourceX = Math.min(image.getWidth() - 1,
                        (int) ((x + 0.5f) * image.getWidth() / targetWidth));
                int offset = base + sourceY * rowStride + sourceX * pixelStride;

                int red = 0;
                int green = 0;
                int blue = 0;
                if (offset >= 0 && offset + 2 < buffer.limit()) {
                    red = buffer.get(offset) & 0xFF;
                    green = buffer.get(offset + 1) & 0xFF;
                    blue = buffer.get(offset + 2) & 0xFF;
                }
                sample[y * targetWidth + x] =
                        0xFF000000 | (red << 16) | (green << 8) | blue;
            }
        }
        return sample;
    }

    private void publishMetrics() {
        if (latestMetrics == null) return;
        String status = String.format(Locale.getDefault(),
                "%s • %d FPS • sample %dx%d • brightness %.0f/255 • contrast %.0f",
                profile,
                framesPerSecond,
                latestMetrics.width,
                latestMetrics.height,
                latestMetrics.averageLuminance,
                latestMetrics.contrast);
        if (PROFILE_GEOMETRY_DASH.equals(profile)) {
            int selectedLevelId = getSharedPreferences(
                    "overlay_studio_screen_capture", MODE_PRIVATE)
                    .getInt("geometry_dash_selected_level_id", 1);
            String runStatus = "run: waiting for HUD progress";
            if (runStartDetector.hasStarted()) {
                runStatus = selectedLevelId == 1 && planProgressTimeline != null
                        && planProgressTimeline.isPausedAt(SystemClock.elapsedRealtime())
                        ? "run: paused" : "run: scrolling";
            }
            status = status + " • " + latestScrollSummary
                    + " • " + latestProgressSummary
                    + " • " + runStatus;
        }
        publishStatus(status);
    }

    private void publishStatus(String status) {
        getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE).edit()
                .putBoolean("active", projection != null && !resourcesReleased)
                .putString("last_status", status)
                .putBoolean("geometry_dash_progress_detected",
                        latestProgressPercent >= 0f && latestProgressUpdatedAt > 0L
                                && SystemClock.elapsedRealtime() - latestProgressUpdatedAt
                                <= PERCENTAGE_OCR_STALE_MS)
                .putFloat("geometry_dash_progress_percent", latestProgressPercent)
                .putLong("geometry_dash_progress_updated_at", latestProgressUpdatedAt)
                .putFloat("geometry_dash_progress_sample_percent", latestProgressSamplePercent)
                .putLong("geometry_dash_progress_sample_updated_at", latestProgressSampleAt)
                .apply();

        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.notify(NOTIFICATION_ID, buildNotification(status));

        Intent update = new Intent(OverlayService.ACTION_SCREEN_ANALYSIS_STATUS);
        update.setPackage(getPackageName());
        update.putExtra(OverlayService.EXTRA_ANALYSIS_STATUS, status);
        sendBroadcast(update);
    }

    private void stopCapture(boolean stopProjection) {
        captureRunning = false;
        if (resourcesReleased) return;
        resourcesReleased = true;
        latestProgressPercent = -1f;
        latestProgressUpdatedAt = 0L;
        latestProgressSamplePercent = -1f;
        latestProgressSampleAt = 0L;
        latestNumericProgressPercent = -1f;
        latestNumericProgressAt = 0L;
        latestVisualProgressPercent = -1f;
        latestVisualProgressAt = 0L;
        hasVisualProgressAnchor = false;
        latestProgressSummary = "HUD progress: capture stopped";
        percentageOcrInFlight.set(false);
        if (percentageTextRecognizer != null) {
            percentageTextRecognizer.close();
            percentageTextRecognizer = null;
        }
        scrollTracker.reset();
        progressStabilizer.reset();
        pendingTimelineRestartAt = 0L;
        pendingTimelineRestartPercent = -1;
        resetRhythmPositionTracking();

        if (displayManager != null && displayListener != null) {
            try {
                displayManager.unregisterDisplayListener(displayListener);
            } catch (Exception ignored) { }
        }
        displayListener = null;
        displayManager = null;

        if (virtualDisplay != null) {
            try {
                virtualDisplay.release();
            } catch (Exception ignored) { }
        }
        virtualDisplay = null;

        if (imageReader != null) {
            try {
                imageReader.setOnImageAvailableListener(null, null);
                imageReader.close();
            } catch (Exception ignored) { }
        }
        imageReader = null;

        MediaProjection oldProjection = projection;
        projection = null;
        if (oldProjection != null) {
            if (projectionCallback != null) {
                try {
                    oldProjection.unregisterCallback(projectionCallback);
                } catch (Exception ignored) { }
            }
            if (stopProjection) {
                try {
                    oldProjection.stop();
                } catch (Exception ignored) { }
            }
        }
        projectionCallback = null;

        if (frameThread != null) {
            frameThread.quitSafely();
        }
        frameThread = null;
        frameHandler = null;

        publishStatus("Screen analysis stopped.");
        stopForeground(true);
    }

    private String safeMessage(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) return "Unknown error";
        return message.length() > 100 ? message.substring(0, 100) : message;
    }

    @Override
    public void onDestroy() {
        stopCapture(true);
        getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE).edit()
                .putBoolean("active", false)
                .putString("last_status", "Not running")
                .apply();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
