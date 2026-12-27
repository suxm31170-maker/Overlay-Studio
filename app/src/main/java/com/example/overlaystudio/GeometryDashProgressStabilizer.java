package com.example.overlaystudio;

/**
 * Prevents isolated OCR mistakes from moving the Geometry Dash rhythm lane
 * backwards. Forward progress is accepted immediately. A lower value is
 * treated as a retry only after a second, nearby low reading confirms it.
 */
public final class GeometryDashProgressStabilizer {
    private static final int RESET_CONFIRMATION_CEILING = 20;
    private static final int MIN_PROGRESS_BEFORE_RESET = 25;
    private static final int MAX_RESET_READING_DIFFERENCE = 12;
    private static final long RESET_CONFIRMATION_WINDOW_MS = 1200L;

    private int currentPercent = -1;
    private int pendingResetPercent = -1;
    private long pendingResetAt;
    private long lastAcceptedAt;

    /**
     * Returns the stable percentage after considering this OCR reading.
     * Invalid readings leave the current estimate unchanged.
     */
    public synchronized int observe(int percent, long nowMs, long staleAfterMs) {
        if (percent < 0 || percent > 100 || nowMs < 0) return currentPercent;

        boolean stale = currentPercent < 0 || lastAcceptedAt <= 0
                || nowMs - lastAcceptedAt > Math.max(0L, staleAfterMs);
        if (stale || percent >= currentPercent) {
            accept(percent, nowMs);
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
        if (confirmsRestart) {
            accept(percent, nowMs);
        } else {
            pendingResetPercent = percent;
            pendingResetAt = nowMs;
        }
        return currentPercent;
    }

    public synchronized long getLastAcceptedAt() {
        return lastAcceptedAt;
    }

    public synchronized void reset() {
        currentPercent = -1;
        lastAcceptedAt = 0L;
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
