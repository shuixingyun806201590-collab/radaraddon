package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S5 (11-12 audit): where a town's defending T-72 may be, and when it may leave, decided without Minecraft. A tank never vanishes
 * in a player's sight unless it was never driven where it stands.
 * <ul>
 * <li>{@link #outOfTown}: a defender of a posted town that stands out of it ({@link SiegeSpotCheck#inTown}) goes back on its sector's
 * seed - a virtual one at once (nobody sees it), a real hull at once only when it is too far out to have driven there (a pooled ship
 * id or a stale position after a reload: the 11-06 beach), else once no player is within {@link #UNSEEN}.</li>
 * <li>{@link #leave}: once its siege is over (won, stopped, city_siege off, the town gone) a virtual defender leaves at once; a real
 * hull stands down (no targets) and leaves when no player is within {@link #UNSEEN}, or after {@link #STAND_DOWN_MAX}.</li>
 * </ul>
 * Pure Java, top-level.
 */
public final class SiegeTankStay {
    public static final int STAY = 0, BACK = 1, WAIT = 2;
    /** No defender vanishes with a player this close (metres): beyond a town street's sight in practice. */
    public static final double UNSEEN = 160.0;
    /** A real hull this far past its town's radius was not driven there (metres): put back even in sight. */
    public static final double TELEPORTED = 400.0;
    /** A siege's defenders stand down at most this long (ticks, 10 min) before they leave whoever is near. */
    public static final long STAND_DOWN_MAX = 10L * 60L * 20L;

    private SiegeTankStay() {
    }

    /** sector: the town sector it stands in (-1 none); fromCentre: metres from the town centre; playerGap: to the nearest player. */
    public static int outOfTown(int sector, double fromCentre, double radius, boolean real, double playerGap) {
        if (SiegeSpotCheck.inTown(sector, fromCentre, radius, real)) return STAY;
        if (!real) return BACK;
        if (fromCentre > radius + TELEPORTED) return BACK;
        return playerGap < UNSEEN ? WAIT : BACK;
    }

    /** A defender of a town whose siege is over: true = leave now; false = stand down (no targets) a while longer. */
    public static boolean leave(boolean real, double playerGap, long overFor) {
        return !real || playerGap >= UNSEEN || overFor >= STAND_DOWN_MAX;
    }
}
