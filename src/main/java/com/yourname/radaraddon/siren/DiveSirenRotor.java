package com.yourname.radaraddon.siren;

/** One 20 Hz integrator per device. Flight path, never block orientation, drives the latch. */
final class DiveSirenRotor {
    private static final double ATTACK = -Math.expm1(-.05 / .55);
    private static final double COAST = -Math.expm1(-.05 / 1.9);
    private static final double PULL_UP = -Math.expm1(-.05 / 1.0);
    private int ticks;
    private boolean running;
    private DiveSirenMode previous;
    double speed, angle;
    float spool;

    void step(DiveSirenConfig config, boolean inhibited, double vx, double vy, double vz) {
        speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (!Double.isFinite(speed)) {
            speed = vy = 0;
            inhibited = true;
        }
        angle = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, -vy / Math.max(.001, speed)))));
        double trigger = config.triggerSpeedMps();
        double threshold = config.diveAngleDeg();
        boolean auto = config.mode() == DiveSirenMode.AUTO_DIVE;
        if (previous != config.mode()) {
            running = false;
            ticks = 0;
            previous = config.mode();
        }
        if (inhibited || config.mode() == DiveSirenMode.DISABLED || speed < .85 * trigger
                || (auto && (angle < threshold - 6 || vy >= -2))) {
            running = false;
            ticks = 0;
        } else if (!running) {
            if (speed >= trigger && (!auto || angle >= threshold)) running = !auto || ++ticks >= 4;
            else ticks = 0;
        }
        double target = 0;
        if (running) {
            double t = unit((angle - threshold + 5) / 20);
            target = unit((speed - .85 * trigger) / (.65 * trigger)) * (auto ? t * t * (3 - 2 * t) : 1);
        }
        double rate = target > spool ? ATTACK : vy > 4 ? PULL_UP : COAST;
        spool += (float) ((target - spool) * rate);
        if (target == 0 && spool < DiveSirenConfig.REST_SPOOL) spool = 0;
    }

    private static double unit(double value) {
        return Math.max(0, Math.min(1, value));
    }
}
