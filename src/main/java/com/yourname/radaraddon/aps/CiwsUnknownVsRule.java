package com.yourname.radaraddon.aps;

/**
 * ECS switch "近防打未知VS" (user 11-04): whether a CIWS may engage a VS hull that is not a TAOV AI vehicle (a player-built
 * hull, a drone, any physics body the TAOV team tables do not know). Pure, all must hold:
 * <ol>
 * <li>the console switch is on (default off: unset IFF players' hulls would be shot);</li>
 * <li>not the gun's own hull, and not a hull touching it (VS sub-hulls: rotors, turrets, docked boats carry no code);</li>
 * <li>not the same non-zero IFF code as the gun (code 0 never matches), not a registry / TAOV ally of the own hull;</li>
 * <li>the hull is big enough to be a body, not debris (largest extent at least {@link #MIN_EXTENT} blocks).</li>
 * </ol>
 * Top-level class.
 */
public final class CiwsUnknownVsRule {
    public static final double MIN_EXTENT = 1.5;
    /** Hulls whose box comes within this many blocks of the own hull box count as attached. */
    public static final double ATTACH_GAP = 4.0;

    private CiwsUnknownVsRule() {}

    public static boolean engage(boolean switchOn, boolean ownHull, boolean touchesOwnHull, int ownCode, int otherCode,
                                 boolean ally, double maxExtent) {
        if (!switchOn || ownHull || touchesOwnHull || ally) return false;
        if (ownCode != 0 && ownCode == otherCode) return false;
        return maxExtent >= MIN_EXTENT;
    }
}
