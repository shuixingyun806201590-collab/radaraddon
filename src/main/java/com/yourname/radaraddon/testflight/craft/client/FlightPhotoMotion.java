package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.client.eo.EoCameraMath;

/** Client-only gesture and optics. All times are monotonic nanoseconds. */
final class FlightPhotoMotion {
    static final long HOLD = 1_500_000_000L;
    private static final double TRANSITION_NANOS = 420_000_000.0;
    private static final double DAMPING_NANOS = 55_000_000.0;
    private static final double END = response(TRANSITION_NANOS / DAMPING_NANOS);
    private final boolean cinematic;
    private long pressed, transition, lastZoom;
    private boolean holding, consumed;
    private double start, remainder, lens = 1;
    private int steps;
    boolean selected;

    FlightPhotoMotion() { this(true); }
    FlightPhotoMotion(boolean cinematic) { this.cinematic = cinematic; }

    void reset() {
        selected = holding = consumed = false;
        start = remainder = 0;
        steps = 0;
        lens = 1;
        transition = lastZoom = 0;
    }

    /** Cancel a partial hold when a menu takes input, without changing the lens or the view. */
    void suspendInput() {
        consumed |= holding;
        holding = false;
        remainder = 0;
    }

    /** Return true once when the original binding should receive a long press. */
    boolean input(boolean click, boolean down, long now) { return input(click, down, now, false); }

    boolean input(boolean click, boolean down, long now, boolean resume) {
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
            if (selected && start == 0 && !resume) { steps = 0; lens = 1; }
            lastZoom = now;
        }
        return false;
    }

    double hold(long now) {
        return holding ? Math.max(0, Math.min(1, (now - pressed) / (double) HOLD)) : 0;
    }

    double blend(long now) {
        long elapsed = now - transition;
        if (elapsed <= 0) return start;
        if (elapsed >= TRANSITION_NANOS) return selected ? 1 : 0;
        double t = elapsed / TRANSITION_NANOS;
        double u = cinematic ? response(elapsed / DAMPING_NANOS) / END
                : t * t * t * (10 + t * (-15 + 6 * t));
        return start + ((selected ? 1 : 0) - start) * u;
    }

    /** Critically damped step with both speed and displacement starting at zero. */
    private static double response(double t) { return 1 - (1 + t) * Math.exp(-t); }

    /** Symmetric exponential ease so both directions around the tail have time to clear the hull. */
    static double armBlend(double seconds) {
        double t = Math.max(0, Math.min(1, seconds / .62));
        double half = .5 * response(Math.min(t, 1 - t) * 4) / response(2);
        return t < .5 ? half : 1 - half;
    }

    /** A manual side change has its own timing, independent of T, zoom and automatic rack selection. */
    static double sideBlend(double seconds) {
        double t = Math.max(0, Math.min(1, seconds / .26));
        return t * t * (3 - 2 * t);
    }

    void scroll(double delta, long now) {
        if (!selected || !Double.isFinite(delta)) return;
        zoom(now);
        double[] movement = EoCameraMath.wheelSteps(remainder, delta);
        remainder = movement[1];
        steps = (int) Math.max(0, Math.min(EoCameraMath.MAGNIFICATION.length - 1, steps + movement[0]));
    }

    boolean highPower() { return selected && steps >= 2; }

    double zoom(long now) {
        double dt = EoCameraMath.deltaSeconds(lastZoom, now);
        lens = EoCameraMath.smoothZoomLog(lens, EoCameraMath.MAGNIFICATION[steps], dt);
        lastZoom = now;
        return Math.pow(lens, blend(now));
    }

    double fov(double degrees, long now) {
        double factor = zoom(now);
        if (factor == 1 || !(degrees > 0 && degrees < 179)) return degrees;
        return Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(degrees * .5)) / factor));
    }
}
