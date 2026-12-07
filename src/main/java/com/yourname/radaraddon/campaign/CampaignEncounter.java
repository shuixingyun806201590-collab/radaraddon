package com.yourname.radaraddon.campaign;

/** Representation policy only: no extra perception, spawn slots, weapons or saved-state migration. */
public final class CampaignEncounter {
    public static final double RANGE = 20000.0;
    public static final double RELEASE_RANGE = 20500.0;
    private CampaignEncounter() {}

    static boolean participating(CampaignUnit unit) {
        return unit != null && unit.alive() && unit.kind.mobile() && CampaignRuntime.committed(unit);
    }

    static double spawnRange(double configured, boolean participating) {
        return participating ? Math.max(configured,RANGE) : configured;
    }

    static double dropRange(double configured, boolean participating) {
        return participating ? Math.max(configured,RELEASE_RANGE) : configured;
    }

    static boolean keepPhysical(boolean participating, double distance) {
        return participating && Double.isFinite(distance) && distance>=0 && distance<=RELEASE_RANGE;
    }
}
