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
    /** Campaign-side stamp base for soldiers' rounds (CampaignCombat / CampaignBases ignore stamped rounds; was SoldierFire.SOURCE). */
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

    /**
     * SOLDIER-4D2a: can a soldier of shooterSide hit this target (its hitscan bodies, and which Musket Mod bullets may land).
     * ENEMY: players and FRIENDLY soldiers; FRIENDLY: ENEMY soldiers only (its rounds pass through players). Anything else
     * (targetIsPlayer false and targetSide NONE: a pet, a crewman, a paratrooper) never.
     */
    public static boolean hittable(int shooterSide, boolean targetIsPlayer, int targetSide) {
        if (targetIsPlayer) return shooterSide == ENEMY;
        return hostile(shooterSide, targetSide);
    }

    /** SOLDIER-4D2a Musket Mod targets: a real player, a Forge / TAOV fake player (an AI seat), a soldier, anything else. */
    public static final int T_PLAYER = 0, T_FAKE = 1, T_SOLDIER = 2, T_OTHER = 3;
    /** What to do with a soldier's Musket Mod bullet hit: leave it, cancel it, cancel and hurt with the player table / the NPC table. */
    public static final int M_PASS = 0, M_CANCEL = 1, M_PLAYER = 2, M_NPC = 3;

    /**
     * SOLDIER-4D2a: a Musket Mod bullet a soldier of shooterSide fired lands on a target (targetKind T_*, targetSide for a soldier).
     * A fake player (an AI seat) as before: left alone. An ENEMY bullet on a real player: the player table (as before). A bullet
     * on a soldier it can hit: the NPC table (same damage with or without Musket Mod). Anything it cannot hit (a FRIENDLY bullet
     * on a player, any bullet on its own side or on a pet / crewman / paratrooper): cancelled - the same bodies the hitscan hits.
     */
    public static int musket(int shooterSide, int targetKind, int targetSide) {
        if (targetKind == T_FAKE) return M_PASS;
        boolean player = targetKind == T_PLAYER;
        if (!hittable(shooterSide, player, targetKind == T_SOLDIER ? targetSide : NONE)) return M_CANCEL;
        return player ? M_PLAYER : M_NPC;
    }

    /** CampaignSource value a soldier's round carries: ENEMY SOURCE - town (always negative); others 0 = no stamp. */
    public static long stamp(int side, int town) {
        return side == ENEMY ? SOURCE - Math.max(0, town) : 0L;
    }
}
