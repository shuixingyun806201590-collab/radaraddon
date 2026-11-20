package com.yourname.radaraddon.campaign;

/**
 * PA-4: when a contested stronghold gets an enemy paratroop drop, and where the run aims.
 * Pure ({@code java.lang} only). Top-level.
 */
public final class CampaignAirdropRules {
    public static final double OFFSET = 150;
    /** Players inside this of the stronghold, and not exempt, let the drop happen. */
    public static final double PLAYER_R = 600;

    private CampaignAirdropRules() {}

    /**
     * One drop per wave, only while the site is actually being fought, the node's reinforcement
     * budget can spare a dispatch, and a non-exempt player is near.
     */
    public static boolean wants(boolean contested, int wave, boolean droppedThisWave, boolean reinfReady, boolean playersNear) {
        return contested && wave >= 0 && !droppedThisWave && reinfReady && playersNear;
    }

    /** The drop point: {@link #OFFSET} from the stronghold toward the owning node. */
    public static double[] point(double siteX, double siteZ, double nodeX, double nodeZ) {
        double dx = nodeX - siteX, dz = nodeZ - siteZ;
        double len = Math.hypot(dx, dz);
        if (len < 1) return new double[] {siteX, siteZ};
        return new double[] {siteX + dx / len * OFFSET, siteZ + dz / len * OFFSET};
    }

    /** Radians, 0 = +Z, from the node toward the stronghold. Same convention as {@code GaDropRun}. */
    public static double heading(double siteX, double siteZ, double nodeX, double nodeZ) {
        return Math.atan2(siteX - nodeX, siteZ - nodeZ);
    }
}
