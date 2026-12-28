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

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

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
    private static final long PERCENTAGE_OCR_INTERVAL_MS = 350L;
    private static final long PERCENTAGE_OCR_STALE_MS = 1800L;
    private static final int PERCENTAGE_OCR_MAX_WIDTH = 1024;
    private static final long DEFAULT_FRAME_INTERVAL_MS = 250L;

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
    private String latestObstacleSummary = "Geometry Dash: waiting for scan";
    private final GeometryDashScrollTracker scrollTracker = new GeometryDashScrollTracker();
    private String latestScrollSummary = "scroll tracking: waiting for frames";
    private float latestProgressPercent = -1f;
    private String latestProgressSummary = "HUD progress: waiting for scan";
    private TextRecognizer percentageTextRecognizer;
    private final AtomicBoolean percentageOcrInFlight = new AtomicBoolean(false);
    private long lastPercentageOcrAt;
    private volatile float latestNumericProgressPercent = -1f;
    private volatile long latestNumericProgressAt;
    private final GeometryDashProgressStabilizer progressStabilizer =
            new GeometryDashProgressStabilizer();
    private float latestBarProgressPercent = -1f;
    private float latestBarProgressConfidence;
    private long lastLiveObstacleBroadcastAt;
    private boolean resourcesReleased = true;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopCapture(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (projection != null) return START_NOT_STICKY;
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
                        ? String.format(Locale.getDefault(), "screen scroll %+d px", scrollTracker.getAccumulatedShiftPixels())
                        : "screen scroll: calibrating";
                GeometryDashProgressBarDetector.Result hudProgress =
                        GeometryDashProgressBarDetector.detect(pixels, sampleWidth, sampleHeight);
                latestBarProgressPercent = hudProgress.found
                        ? hudProgress.progressPercent : -1f;
                latestBarProgressConfidence = hudProgress.found
                        ? hudProgress.confidence : 0f;
                updateProgressEstimate(now);
                maybeReadDisplayedPercentage(image, now);
                GeometryDashObstacleDetector.Result obstacleResult =
                        GeometryDashObstacleDetector.detect(pixels, sampleWidth, sampleHeight);
                latestObstacleSummary =
                        GeometryDashObstacleDetector.formatSummary(obstacleResult);
                publishLiveObstacleDetections(obstacleResult, now);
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
        int left = Math.round(sourceWidth * 0.14f);
        int right = Math.round(sourceWidth * 0.86f);
        int top = Math.round(sourceHeight * 0.015f);
        int bottom = Math.round(sourceHeight * 0.23f);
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
            percentageTextRecognizer.process(InputImage.fromBitmap(ocrBitmap, 0))
                    .addOnSuccessListener(result -> {
                        int percent = GeometryDashPercentageReader.parsePercent(result.getText());
                        postPercentageOcrResult(percent);
                    })
                    .addOnFailureListener(error -> postPercentageOcrResult(-1))
                    .addOnCompleteListener(task -> {
                        if (!ocrBitmap.isRecycled()) ocrBitmap.recycle();
                    });
        } catch (Exception error) {
            percentageOcrInFlight.set(false);
            if (crop != null && !crop.isRecycled()) crop.recycle();
        }
    }

    private void postPercentageOcrResult(int percent) {
        Handler handler = frameHandler;
        if (handler == null) {
            percentageOcrInFlight.set(false);
            return;
        }
        handler.post(() -> {
            percentageOcrInFlight.set(false);
            if (resourcesReleased) return;

            long now = SystemClock.elapsedRealtime();
            if (percent >= 0 && percent <= 100) {
                int stablePercent = progressStabilizer.observe(
                        percent, now, PERCENTAGE_OCR_STALE_MS);
                if (stablePercent >= 0) {
                    latestNumericProgressPercent = stablePercent;
                    latestNumericProgressAt = progressStabilizer.getLastAcceptedAt();
                }
            }
            updateProgressEstimate(now);
            publishMetrics();
        });
    }

    private void updateProgressEstimate(long now) {
        boolean textIsFresh = latestNumericProgressPercent >= 0f
                && now - latestNumericProgressAt <= PERCENTAGE_OCR_STALE_MS;
        if (textIsFresh) {
            latestProgressPercent = latestNumericProgressPercent;
            if (latestBarProgressPercent >= 0f) {
                float difference = Math.abs(latestNumericProgressPercent
                        - latestBarProgressPercent);
                latestProgressSummary = String.format(Locale.getDefault(),
                        "HUD %.0f%% text • bar %.0f%% (Δ %.0f%%)",
                        latestNumericProgressPercent,
                        latestBarProgressPercent,
                        difference);
            } else {
                latestProgressSummary = String.format(Locale.getDefault(),
                        "HUD %.0f%% text • bar unavailable",
                        latestNumericProgressPercent);
            }
        } else if (latestBarProgressPercent >= 0f) {
            latestProgressPercent = latestBarProgressPercent;
            latestProgressSummary = String.format(Locale.getDefault(),
                    "HUD %.1f%% bar only • waiting for %% text",
                    latestBarProgressPercent);
        } else {
            latestProgressPercent = -1f;
            latestProgressSummary = "HUD progress: waiting for % text/bar";
        }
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

    private void publishLiveObstacleDetections(
            GeometryDashObstacleDetector.Result result, long now) {
        if (now - lastLiveObstacleBroadcastAt < 140L) return;
        lastLiveObstacleBroadcastAt = now;

        JSONArray events = new JSONArray();
        if (result != null && result.landscape) {
            for (GeometryDashObstacleDetector.Detection detection : result.detections) {
                try {
                    JSONObject event = new JSONObject();
                    event.put("x", detection.distancePercent(result.width));
                    event.put("category", detection.type);
                    event.put("label", detection.type);
                    event.put("confidence", detection.confidence);
                    events.put(event);
                } catch (JSONException ignored) {
                    // Skip malformed detection data; remaining cues are still useful.
                }
            }
        }

        Intent update = new Intent(
                OverlayService.ACTION_GEOMETRY_DASH_LIVE_DETECTIONS);
        update.setPackage(getPackageName());
        update.putExtra(OverlayService.EXTRA_LIVE_DETECTIONS, events.toString());
        sendBroadcast(update);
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
            status = status + " • " + latestObstacleSummary + " • " + latestScrollSummary
                    + " • " + latestProgressSummary;
        }
        publishStatus(status);
    }

    private void publishStatus(String status) {
        getSharedPreferences("overlay_studio_screen_capture", MODE_PRIVATE).edit()
                .putBoolean("active", projection != null && !resourcesReleased)
                .putString("last_status", status)
                .putBoolean("geometry_dash_progress_detected", latestProgressPercent >= 0f)
                .putFloat("geometry_dash_progress_percent", latestProgressPercent)
                .putLong("geometry_dash_progress_updated_at", SystemClock.elapsedRealtime())
                .apply();

        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.notify(NOTIFICATION_ID, buildNotification(status));

        Intent update = new Intent(OverlayService.ACTION_SCREEN_ANALYSIS_STATUS);
        update.setPackage(getPackageName());
        update.putExtra(OverlayService.EXTRA_ANALYSIS_STATUS, status);
        sendBroadcast(update);
    }

    private void stopCapture(boolean stopProjection) {
        if (resourcesReleased) return;
        resourcesReleased = true;
        latestProgressPercent = -1f;
        latestNumericProgressPercent = -1f;
        latestBarProgressPercent = -1f;
        latestProgressSummary = "HUD progress: capture stopped";
        percentageOcrInFlight.set(false);
        if (percentageTextRecognizer != null) {
            percentageTextRecognizer.close();
            percentageTextRecognizer = null;
        }
        scrollTracker.reset();
        progressStabilizer.reset();
        lastLiveObstacleBroadcastAt = 0L;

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
