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
        double dy = goalYaw - yaw, dp = goalPitch - pitch;
        double length = Math.hypot(dy, dp), budget = 120.0 * Math.max(0.0, Math.min(.1, seconds));
        double scale = length == 0.0 ? 0.0 : Math.min(1.0, budget / length);
        return new EoAngles(yaw + dy * scale, pitch + dp * scale);
    }
}
