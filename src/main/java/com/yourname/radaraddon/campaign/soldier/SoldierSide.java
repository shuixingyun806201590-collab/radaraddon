package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-4D1 (PL-022): which side a soldier fights for, and every rule that depends on it - kept here as pure functions defined
 * for all inputs. ENEMY: the campaign's soldiers (SiegeSoldier); FRIENDLY: the player's soldiers (SOLDIER-4D2); NONE: the source
 * is not a soldier (a player, a campaign gun, a vehicle). For an ENEMY target / listener the rules equal the baseline formula
 * {@code fromSoldier || stamped} cell for cell; a FRIENDLY one is spared only by its own side (the campaign's stamped fire hurts
 * it, so does a player). Pure Java, top-level.
 */
public final class SoldierSide {
    public static final int NONE = -1, ENEMY = 0, FRIENDLY = 1;
    /** Campaign-side stamp base for soldiers' rounds (SoldierFire.SOURCE points here; CampaignCombat / CampaignBases ignore stamped rounds). */
    public static final long SOURCE = -870000L;

    private SoldierSide() {}

    static boolean soldier(int side) {
        return side == ENEMY || side == FRIENDLY;
    }

    /** Two soldier sides that differ. A non-soldier (NONE) is never "hostile" here (players are handled by their own rule). */
    public static boolean hostile(int a, int b) {
        return soldier(a) && soldier(b) && a != b;
    }

    /**
     * Does a hit from a source of sourceSide (stamped: the round carries CampaignSource) do nothing to a soldier of targetSide.
     * ENEMY target: sourceSide == ENEMY || stamped (the baseline). FRIENDLY target: only its own side. NONE target: never.
     */
    public static boolean immune(int targetSide, int sourceSide, boolean stamped) {
        if (targetSide == ENEMY) return sourceSide == ENEMY || stamped;
        if (targetSide == FRIENDLY) return sourceSide == FRIENDLY;
        return false;
    }

    /** Is a blast "our own" for a listener of listenerSide (no ducking for it). Same table as {@link #immune}. */
    public static boolean own(int listenerSide, int sourceSide, boolean stamped) {
        if (listenerSide == ENEMY) return sourceSide == ENEMY || stamped;
        if (listenerSide == FRIENDLY) return sourceSide == FRIENDLY;
        return false;
    }

    /** CampaignSource value a soldier's round carries: ENEMY SOURCE - town (always negative); others 0 = no stamp. */
    public static long stamp(int side, int town) {
        return side == ENEMY ? SOURCE - Math.max(0, town) : 0L;
    }
}
