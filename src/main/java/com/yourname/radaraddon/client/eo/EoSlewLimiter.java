package com.yourname.radaraddon.client.eo;

/** Mechanical rate cap with at most 100 ms of retained movement; no acceleration or inertia. */
public final class EoSlewLimiter {
    public static final double RATE = 120.0;
    private double pendingYaw, pendingPitch, idle, yaw, pitch;

    public void step(double inputYaw, double inputPitch, double seconds) {
        double dt = Math.max(0.0, Math.min(0.1, seconds));
        idle = inputYaw != 0.0 || inputPitch != 0.0 ? 0.0 : idle + dt;
        pendingYaw += inputYaw;
        pendingPitch += inputPitch;
        double length = Math.hypot(pendingYaw, pendingPitch);
        if (length > RATE * 0.1) {
            double scale = RATE * 0.1 / length;
            pendingYaw *= scale;
            pendingPitch *= scale;
            length = RATE * 0.1;
        }
        if (idle > 0.1) { pendingYaw = pendingPitch = 0.0; length = 0.0; }
        double scale = length == 0.0 ? 0.0 : Math.min(1.0, RATE * dt / length);
        yaw = pendingYaw * scale;
        pitch = pendingPitch * scale;
        pendingYaw -= yaw;
        pendingPitch -= pitch;
    }

    public double yaw() { return yaw; }
    public double pitch() { return pitch; }
    public void clear() { pendingYaw = pendingPitch = idle = yaw = pitch = 0.0; }
}
