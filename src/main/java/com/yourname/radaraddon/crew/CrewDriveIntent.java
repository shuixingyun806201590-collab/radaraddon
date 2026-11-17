package com.yourname.radaraddon.crew;

/**
 * CREW-P2 (card 3.1, TK-018 4b): what the driver is told to do - generic, no track / wheel types (a later walker or aircraft
 * back end takes the same intent). {@code throttle} −1..1 (+ forward), {@code steerRight} −1..1 (+ turn right), {@code brake}
 * 0..1. Pure, immutable, top-level.
 */
public record CrewDriveIntent(double throttle, double steerRight, double brake) {
    public static final CrewDriveIntent ZERO = new CrewDriveIntent(0, 0, 0);

    public CrewDriveIntent {
        throttle = clamp(throttle, -1, 1);
        steerRight = clamp(steerRight, -1, 1);
        brake = clamp(brake, 0, 1);
    }

    static double clamp(double v, double lo, double hi) {
        return Double.isFinite(v) ? Math.max(lo, Math.min(hi, v)) : 0;
    }
}
