package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.client.eo.EoCameraMath;

/** Client-only gesture and optics. All times are monotonic nanoseconds. */
final class FlightPhotoMotion {
    static final long HOLD = 1_500_000_000L;
    private long pressed, transition, lastZoom;
    private boolean holding, consumed;
    private double start, steps, remainder, lens = 1;
    boolean selected;

    void reset() {
        selected = holding = consumed = false;
        start = steps = remainder = 0;
        lens = 1;
        transition = lastZoom = 0;
    }

    /** Return true once when the original binding should receive a long press. */
    boolean input(boolean click, boolean down, long now) {
        if (consumed) {
            if (!down) consumed = false;
            return false;
        }
        if (!holding && click) {
            holding = true;
            pressed = now;
        }
        if (!holding) return false;
        if (now - pressed >= HOLD) {
            reset();
            consumed = down;
            return true;
        }
        if (!down) {
            holding = false;
            start = blend(now);
            selected = !selected;
            transition = now;
            remainder = 0;
            if (selected && start == 0) { steps = 0; lens = 1; }
            lastZoom = now;
        }
        return false;
    }

    double hold(long now) {
        return holding ? Math.max(0, Math.min(1, (now - pressed) / (double) HOLD)) : 0;
    }

    double blend(long now) {
        double t = Math.max(0, Math.min(1, (now - transition) / 420_000_000.0));
        double u = t * t * t * (10 + t * (-15 + 6 * t));
        return start + ((selected ? 1 : 0) - start) * u;
    }

    void scroll(double delta, long now) {
        if (!selected || !Double.isFinite(delta)) return;
        zoom(now);
        double[] movement = EoCameraMath.wheelSteps(remainder, delta);
        remainder = movement[1];
        steps = Math.max(0, Math.min(8, steps + movement[0]));
    }

    double zoom(long now) {
        double dt = EoCameraMath.deltaSeconds(lastZoom, now);
        lens = EoCameraMath.smoothZoomLog(lens, Math.pow(2, steps / 4), dt);
        lastZoom = now;
        return Math.pow(lens, blend(now));
    }

    double fov(double degrees, long now) {
        double factor = zoom(now);
        if (factor == 1 || !(degrees > 0 && degrees < 179)) return degrees;
        return Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(degrees * .5)) / factor));
    }
}
