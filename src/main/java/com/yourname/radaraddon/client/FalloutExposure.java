package com.yourname.radaraddon.client;

/** Camera-only, frame-rate independent envelope. Use 35 client ticks even for a faint edge. */
final class FalloutExposure {
    private static final int FADE_TICKS = 35;
    private float previous, current, exit;
    private int elapsed;

    void reset() {
        previous = current = exit = 0;
        elapsed = 0;
    }

    void tick(float intensity) {
        previous = current;
        if (intensity > 0) {
            current += .24f * (intensity - current);
            if (Math.abs(current - intensity) < .0001f) current = intensity;
            elapsed = 0;
        } else if (current > 0) {
            if (elapsed == 0) exit = current;
            float t = ++elapsed / (float) FADE_TICKS;
            current = exit * (1 - t*t*(3-2*t));
        }
    }

    float sample(float partialTick) {
        return previous + (current-previous)*Math.min(1,Math.max(0,partialTick));
    }
}
