package com.yourname.radaraddon.dhground.client.cloud;

/** Render thread only. Limit just the volume integration, never the main colour,
 * scene depth, UI, particle visibility or the per-pixel silhouette recovery. */
final class CloudFrameBudget {
    private int width, height, requested = -1, warm, count, slow, pressured, recovered;
    private long last;
    private boolean balanced;

    void reset() {
        last = 0;
        requested = -1;
        balanced = false;
        clearWindow();
    }

    private void clearWindow() {
        count = slow = pressured = recovered = 0;
        warm = 90;
    }

    int sample(long now, int w, int h, int quality, boolean active) {
        if (requested != quality || w != width || h != height) {
            reset();
            width = w;
            height = h;
            requested = quality;
        }
        if (quality != 2 || (long) w * h < 1_900_000L) return quality;
        long dt = now - last;
        last = now;
        if (!active || dt <= 0 || dt > 250_000_000L) {
            clearWindow();
        } else if (warm > 0) {
            warm--;
        } else if (dt < 50_000_000L) {
            // Ignore exceptional stalls. Only recurring misses can lower the grid.
            // Two windows to yield, ten much faster windows to restore full detail.
            if (dt > (balanced ? 9_500_000L : 14_285_714L)) slow++;
            if (++count == 120) {
                pressured = !balanced && slow >= 24 ? pressured + 1 : 0;
                recovered = balanced && slow <= 6 ? recovered + 1 : 0;
                if (pressured >= 2 || recovered >= 10) {
                    balanced = !balanced;
                    clearWindow();
                }
                count = slow = 0;
            }
        }
        return balanced ? 1 : 2;
    }
}
