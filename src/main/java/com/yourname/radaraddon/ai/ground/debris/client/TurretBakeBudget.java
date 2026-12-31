package com.yourname.radaraddon.ai.ground.debris.client;

/** One allowance across all wrecks, cameras and passes. Charge actual preparation time only. */
final class TurretBakeBudget {
    static final long LIMIT = 1_250_000;
    private long frame=Long.MIN_VALUE, remaining;
    private int slices;

    long deadline(long stamp,long now) {
        if (frame!=stamp) {
            frame=stamp;
            remaining=LIMIT;
            slices=64;
        }
        return remaining>0 && slices>0 ? now+remaining : now;
    }

    void charge(long elapsed) {
        remaining-=Math.max(0,elapsed);
        slices--;
    }
}
