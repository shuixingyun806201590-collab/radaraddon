package com.yourname.radaraddon.siren;

import net.minecraft.world.phys.Vec3;

/** One 20 Hz integrator per device. Flight path, never block orientation, drives the latch. */
final class DiveSirenRotor {
    private static final double ATTACK = -Math.expm1(-.05 / .55);
    private static final double COAST = -Math.expm1(-.05 / 1.9);
    private static final double PULL_UP = -Math.expm1(-.05 / 1.0);
    private int ticks;
    private boolean running;
    private DiveSirenMode previous;
    private DiveSirenVelocity clientVelocity;
    private int missing;
    double speed, angle;
    float spool;

    boolean stepClient(DiveSirenConfig config, boolean inhibited, Vec3 sample) {
        if (sample != null) {
            if (clientVelocity == null) clientVelocity = new DiveSirenVelocity();
            missing = 0;
        } else if (clientVelocity == null || ++missing > DiveSirenVelocity.HOLD) {
            clientVelocity = null;
            step(config, true, 0, 0, 0);
            return false;
        }
        Vec3 v = clientVelocity.step(sample);
        step(config, inhibited, v.x, v.y, v.z);
        return true;
    }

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
