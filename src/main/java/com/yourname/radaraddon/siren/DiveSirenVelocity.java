package com.yourname.radaraddon.siren;

import net.minecraft.world.phys.Vec3;

/** Client velocity in m/s. Feed once per game tick, never once per rendered frame. */
public final class DiveSirenVelocity {
    private static final double ALPHA = .15, MAX_STEP = 6, JUMP = 15;
    static final int HOLD = 2;
    private Vec3 smoothed;
    private int jumps;

    public Vec3 step(Vec3 sample) {
        if (sample == null || !Double.isFinite(sample.lengthSqr())) sample = Vec3.ZERO;
        if (smoothed == null) return smoothed = sample;
        double delta = smoothed.distanceToSqr(sample);
        // A lost update can read as a stop or a very large catch-up velocity.
        if (delta > JUMP * JUMP || sample.lengthSqr() == 0 && delta > 0) {
            if (jumps < HOLD) {
                jumps++;
                return smoothed;
            }
        } else jumps = 0;
        if (delta < 1e-12) return smoothed = sample;
        return smoothed = smoothed.lerp(sample, Math.min(ALPHA, MAX_STEP / Math.sqrt(delta)));
    }

    public void reset() {
        smoothed = null;
        jumps = 0;
    }
}
