package com.yourname.radaraddon.flight;

/** Immutable actuator/autopilot limits. Axes are body X/Y/Z; angles and rates use radians. */
public record ControlSurfaceProfile(int axes, double maxDeflectionRad, double slewRadPerSecond,
        double attitudeGain, double rateDamping, double deploymentSeconds) {
    public static final int X = 1, Y = 2, Z = 4;
    public static final ControlSurfaceProfile NONE = new ControlSurfaceProfile(0, 0, 0, 0, 0, 0);
    public ControlSurfaceProfile {
        if ((axes & ~7) != 0 || axes < 0 || !finite(maxDeflectionRad) || maxDeflectionRad > Math.PI / 2
                || !finite(slewRadPerSecond) || !finite(attitudeGain) || !finite(rateDamping)
                || !finite(deploymentSeconds) || (axes != 0 && (maxDeflectionRad == 0 || slewRadPerSecond == 0)))
            throw new IllegalArgumentException("Invalid control surface limits");
    }
    private static boolean finite(double v) { return Double.isFinite(v) && v >= 0; }
    public boolean accepts(MunitionState state) {
        return axis(state.surfaceX,X) && axis(state.surfaceY,Y) && axis(state.surfaceZ,Z);
    }
    private boolean axis(double v,int mask) {
        return Double.isFinite(v) && Math.abs(v)<=maxDeflectionRad && ((axes&mask)!=0 || v==0);
    }
}
