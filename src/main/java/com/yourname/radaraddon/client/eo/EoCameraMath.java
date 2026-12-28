package com.yourname.radaraddon.client.eo;

/** Frame-rate independent optical input math. Angles are degrees, time is seconds. */
public final class EoCameraMath {
    public static final double ZOOM_TIME_SECONDS = 0.080;

    private EoCameraMath() {}

    public static double screenGain(double fov, double referenceFov) {
        double current = Math.max(1.0, Math.min(160.0, fov));
        double reference = Math.max(1.0, Math.min(160.0, referenceFov));
        return Math.tan(Math.toRadians(current * 0.5)) / Math.tan(Math.toRadians(reference * 0.5));
    }

    public static double smoothZoom(double current, double target, double seconds) {
        if (!Double.isFinite(current) || !Double.isFinite(target)) return 1.0;
        if (!(seconds > 0.0) || !Double.isFinite(seconds)) return current;
        return target + (current - target) * Math.exp(-seconds / ZOOM_TIME_SECONDS);
    }

    public static double deltaSeconds(long previousNanos, long nowNanos) {
        return previousNanos == 0L ? 0.0 : Math.max(0.0, Math.min(0.25, (nowNanos - previousNanos) * 1.0e-9));
    }

    /** Screen-axis motion with an upright image. Integrating sec(pitch) avoids loss of horizontal
     * sensitivity near the ground-looking pole and is independent of how a stroke is split into frames. */
    public static EoAngles slewScreen(double yaw, double pitch, double horizontal, double vertical) {
        double nextPitch = Math.max(-89.5, Math.min(89.5, pitch + vertical));
        double p0 = Math.toRadians(Math.max(-89.5, Math.min(89.5, pitch)));
        double p1 = Math.toRadians(nextPitch);
        double gain = Math.abs(p1 - p0) < 1e-8 ? 1.0 / Math.cos(p0)
                : (mercator(p1) - mercator(p0)) / (p1 - p0);
        double nextYaw = yaw + horizontal * gain;
        return new EoAngles(nextYaw, nextPitch);
    }

    /** Keep a large swipe's direction without letting its requested rotation wrap across the pole. */
    public static EoAngles slewScreenIntent(double yaw, double pitch, double horizontal, double vertical) {
        EoAngles goal = slewScreen(yaw, pitch, horizontal, vertical);
        double dy = goal.yaw() - yaw, dp = goal.pitch() - pitch;
        double length = Math.hypot(dy, dp), scale = length > 12.0 ? 12.0 / length : 1.0;
        return new EoAngles(yaw + dy * scale, pitch + dp * scale);
    }

    private static double mercator(double pitch) { return Math.log(Math.tan(Math.PI * 0.25 + pitch * 0.5)); }

    /** Mechanical axes, after screen gain and world-to-mount conversion. */
    public static EoAngles limitGimbal(double yaw, double pitch, double goalYaw, double goalPitch, double seconds) {
        return limitGimbal(yaw, pitch, goalYaw, goalPitch, seconds, 120.0);
    }

    public static EoAngles limitGimbal(double yaw, double pitch, double goalYaw, double goalPitch, double seconds,
                                       double degreesPerSecond) {
        double dy = goalYaw - yaw, dp = goalPitch - pitch;
        double length = Math.hypot(dy, dp), budget = Math.max(0.0, degreesPerSecond) * Math.max(0.0, Math.min(.1, seconds));
        double scale = length == 0.0 ? 0.0 : Math.min(1.0, budget / length);
        return new EoAngles(yaw + dy * scale, pitch + dp * scale);
    }

    // ---- Targeting-pod feel (War Thunder style): fixed optics, stepped zoom, a gimbal that keeps up. ----

    /** Reference vertical FOV the wire value {@code zoom} is relative to (zoom = fov / REF_FOV). */
    public static final double REF_FOV = 70.0;
    /**
     * Pod fields of view, wide to narrow, in degrees. Independent of the player's own FOV setting:
     * a 110-degree player must not get a 110-degree pod. The narrowest field stays inside the server minimum of 3.5 degrees.
     */
    public static final double[] MAGNIFICATION = {1, 2, 4, 6, 10};
    public static final double[] POD_FOV = java.util.Arrays.stream(MAGNIFICATION)
            .map(m -> 2 * Math.toDegrees(Math.atan(Math.tan(Math.toRadians(20)) / m))).toArray();

    public static double opticalRate(double wideRate, double magnification) {
        // A flick should not carry the scene through several fields after the hand stops.
        return wideRate / Math.max(1, magnification / 2);
    }
    public static final String[] POD_FOV_NAME = {"WIDE", "MED", "NAR", "NAR2", "NAR3"};
    /** Fast enough that a mouse flick at the widest step is never felt as lag; angle limits still apply. */
    public static final double POD_GIMBAL_RATE = 540.0;
    /** Zoom motor time constant in log-FOV space: equal time for every step. */
    public static final double POD_ZOOM_SECONDS = 0.11;
    /** Track-point smoothing between 10 Hz observations; short enough not to lag a crossing target. */
    public static final double TRACK_SMOOTH_SECONDS = 0.06;

    public static double fovMulOfLevel(int level) {
        int i = Math.max(0, Math.min(POD_FOV.length - 1, level));
        return POD_FOV[i] / REF_FOV;
    }

    /** Nearest step for any stored zoom, including values saved by the old continuous zoom. */
    public static int levelOfFovMul(double fovMul) {
        if (!Double.isFinite(fovMul) || fovMul <= 0.0) return 1;
        double fov = Math.log(fovMul * REF_FOV);
        int best = 0;
        double bestErr = Double.MAX_VALUE;
        for (int i = 0; i < POD_FOV.length; i++) {
            double err = Math.abs(Math.log(POD_FOV[i]) - fov);
            if (err < bestErr) { bestErr = err; best = i; }
        }
        return best;
    }

    /**
     * Wheel to whole steps. Fractional (touchpad) deltas accumulate; returns {stepsToApply, remainder}.
     * Positive scroll zooms in (narrower field).
     */
    public static double[] wheelSteps(double accumulated, double delta) {
        double total = accumulated + (Double.isFinite(delta) ? delta : 0.0);
        double whole = total >= 0 ? Math.floor(total) : Math.ceil(total);
        return new double[]{whole, total - whole};
    }

    /** Exponential approach in log space, so 40->20 takes as long as 7->3.5. */
    public static double smoothZoomLog(double current, double target, double seconds) {
        if (!(current > 0.0) || !(target > 0.0) || !Double.isFinite(current) || !Double.isFinite(target)) return target > 0.0 ? target : 1.0;
        if (!(seconds > 0.0) || !Double.isFinite(seconds)) return current;
        double lc = Math.log(current), lt = Math.log(target);
        return Math.exp(lt + (lc - lt) * Math.exp(-seconds / POD_ZOOM_SECONDS));
    }

    /** Frame-rate independent exponential approach for one coordinate. */
    public static double approach(double current, double target, double seconds, double timeConstant) {
        if (!Double.isFinite(current)) return target;
        if (!(seconds > 0.0) || !(timeConstant > 0.0)) return current;
        return target + (current - target) * Math.exp(-Math.min(seconds, 0.25) / timeConstant);
    }

    /** Pixel half-size of a track gate for an object of the given radius at range, inside readable bounds. */
    public static int gateHalfPixels(double objectRadius, double range, double fovDeg, int screenHeight) {
        if (!(range > 0.5) || !(fovDeg > 0.0) || screenHeight <= 0 || !Double.isFinite(objectRadius)) return 12;
        double angular = Math.atan2(Math.max(0.25, objectRadius), range);
        double half = angular / Math.toRadians(fovDeg * 0.5) * screenHeight * 0.5;
        return (int) Math.round(Math.max(9.0, Math.min(screenHeight * 0.22, half * 1.25)));
    }
}
