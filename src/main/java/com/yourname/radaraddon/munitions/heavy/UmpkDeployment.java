package com.yourname.radaraddon.munitions.heavy;

/** Shared game animation clock in ticks; world translation is never part of the deployment. */
public final class UmpkDeployment {
    public static final int WING_START = 10, ROLL_START = 13, OPEN = 36;
    private UmpkDeployment() {}

    public static float age(long now, long releasedAt, float partialTick) {
        if (releasedAt < 0) return 0;
        return (float) Math.max(0, Math.min(OPEN, (double) now - releasedAt + partialTick));
    }
    public static boolean open(float age) { return age >= OPEN; }
}
