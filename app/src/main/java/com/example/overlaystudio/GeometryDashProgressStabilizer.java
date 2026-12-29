package com.example.overlaystudio;

/**
 * Prevents isolated OCR mistakes from moving the Geometry Dash rhythm lane
 * backwards or skipping across the level on a single OCR mistake. Forward
 * progress is rate-limited; a lower value is treated as a retry only after a
 * second, nearby low reading confirms it.
 */
public final class GeometryDashProgressStabilizer {
    private static final float MAX_FORWARD_PERCENT_PER_SECOND = 10f;
    private static final int MIN_FORWARD_STEP_ALLOWANCE = 2;
    // A real Geometry Dash death/retry returns the HUD close to 0%.
    // Detect it even when the player dies in the opening few seconds.
    private static final int RESET_CONFIRMATION_CEILING = 2;
    private static final int MIN_PROGRESS_BEFORE_RESET = 1;
    private static final int MAX_RESET_READING_DIFFERENCE = 2;
    private static final long RESET_CONFIRMATION_WINDOW_MS = 1800L;

    private int currentPercent = -1;
    private int pendingResetPercent = -1;
    private long pendingResetAt;
    private long lastAcceptedAt;
    private boolean lastObservationWasReset;

    /**
     * Returns the stable percentage after considering this OCR reading.
     * Invalid readings leave the current estimate unchanged.
     */
    public synchronized int observe(int percent, long nowMs, long staleAfterMs) {
        lastObservationWasReset = false;
        if (percent < 0 || percent > 100 || nowMs < 0) return currentPercent;

        if (currentPercent < 0) {
            accept(percent, nowMs);
            return currentPercent;
        }

        // A retry can show 0%, then 1%. Check the pending low reading before
        // ordinary forward progress so that 1% is not mistaken for the old run.
        if (pendingResetPercent >= 0) {
            boolean confirmsRestart = nowMs >= pendingResetAt
                    && nowMs - pendingResetAt <= RESET_CONFIRMATION_WINDOW_MS
                    && percent <= RESET_CONFIRMATION_CEILING
                    && Math.abs(percent - pendingResetPercent) <= MAX_RESET_READING_DIFFERENCE;
            if (confirmsRestart) {
                accept(percent, nowMs);
                lastObservationWasReset = true;
                return currentPercent;
            }
            if (nowMs < pendingResetAt
                    || nowMs - pendingResetAt > RESET_CONFIRMATION_WINDOW_MS
                    || percent > RESET_CONFIRMATION_CEILING) {
                clearPendingReset();
            }
        }

        if (percent >= currentPercent) {
            long elapsed = Math.max(0L, nowMs - lastAcceptedAt);
            int allowedStep = Math.max(MIN_FORWARD_STEP_ALLOWANCE,
                    (int) Math.ceil(elapsed * MAX_FORWARD_PERCENT_PER_SECOND / 1000d));
            if (percent - currentPercent <= allowedStep) {
                accept(percent, nowMs);
            }
            // Ignore impossible forward jumps. As time passes, a genuine later
            // reading can become reachable from the last accepted percentage.
            return currentPercent;
        }

        boolean looksLikeRestart = currentPercent >= MIN_PROGRESS_BEFORE_RESET
                && percent <= RESET_CONFIRMATION_CEILING;
        if (!looksLikeRestart) {
            clearPendingReset();
            return currentPercent;
        }

        boolean confirmsRestart = pendingResetPercent >= 0
                && nowMs >= pendingResetAt
                && nowMs - pendingResetAt <= RESET_CONFIRMATION_WINDOW_MS
                && Math.abs(percent - pendingResetPercent) <= MAX_RESET_READING_DIFFERENCE;
        pendingResetPercent = percent;
        pendingResetAt = nowMs;
        return currentPercent;
    }

    public synchronized boolean wasLastObservationReset() {
        return lastObservationWasReset;
    }

    public synchronized long getLastAcceptedAt() {
        return lastAcceptedAt;
    }

    public synchronized void reset() {
        currentPercent = -1;
        lastAcceptedAt = 0L;
        lastObservationWasReset = false;
        clearPendingReset();
    }

    private void accept(int percent, long nowMs) {
        currentPercent = percent;
        lastAcceptedAt = nowMs;
        clearPendingReset();
    }

    private void clearPendingReset() {
        pendingResetPercent = -1;
        pendingResetAt = 0L;
    }
}
