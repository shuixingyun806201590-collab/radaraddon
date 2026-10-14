package com.yourname.radaraddon.client.eo;

/** One owner drains mouse movement once per render frame; no dead zone or throw-away threshold. */
public final class EoInputBuffer {
    private double yaw;
    private double pitch;

    public void add(double yawDegrees, double pitchDegrees) {
        if (Double.isFinite(yawDegrees)) yaw += yawDegrees;
        if (Double.isFinite(pitchDegrees)) pitch += pitchDegrees;
    }

    public double takeYaw() { double value = yaw; yaw = 0.0; return value; }
    public double takePitch() { double value = pitch; pitch = 0.0; return value; }
    public void clear() { yaw = 0.0; pitch = 0.0; }
}
