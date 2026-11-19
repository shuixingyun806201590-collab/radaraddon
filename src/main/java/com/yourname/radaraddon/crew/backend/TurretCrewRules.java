package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.CrewGunRules;
import com.yourname.radaraddon.turret.TurretLease;

/**
 * CREW-P3T part B (card 3.2): the pure rules of the crew gunner on a turret (ring + trunnion gun) - which turret, who else holds
 * it, where the rounds come from. Pure Java (the turret's lease constants only), so {@code tools/ai/test_crew_rules.py} runs the
 * very code {@link TurretGunBackend} uses. Top-level.
 */
public final class TurretCrewRules {
    private TurretCrewRules() {}

    /**
     * The turret's lease holder as the crew's owner value (card 3.2, review H1): FREE and CREW (the crew itself - P3 has no
     * "crew" owner) are free to the crew, AI is our AI (a player gunner takes it over, user 11-18 Q9: the crew outranks the AI
     * in the lease), HAND ({@code /radar_turret}) a player's own hands.
     */
    public static int owner(int leaseHolder) {
        if (leaseHolder == TurretLease.HAND) return CrewGunRules.OWNER_HAND;
        if (leaseHolder == TurretLease.AI) return CrewGunRules.OWNER_AI;
        return CrewGunRules.OWNER_FREE;
    }

    /**
     * User 11-18 (Q-T2): of the turrets' cells {x, y, z} (shipyard), the index of the one nearest to the gunner's seat cell
     * (squared distance of the cells); equally near: the first in shipyard order (y, then z, then x - smallest first; as
     * {@code TurretGunPort.nearest}). -1: none (null / empty / no seat).
     */
    public static int nearest(int[][] cells, int[] seat) {
        if (cells == null || seat == null || seat.length < 3) return -1;
        int best = -1;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < cells.length; i++) {
            int[] c = cells[i];
            if (c == null || c.length < 3) continue;
            long dx = c[0] - seat[0], dy = c[1] - seat[1], dz = c[2] - seat[2];
            long d = dx * dx + dy * dy + dz * dz;
            if (d < bestD || d == bestD && before(c, cells[best])) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /** Shipyard order: y, then z, then x. */
    static boolean before(int[] a, int[] b) {
        if (a[1] != b[1]) return a[1] < b[1];
        if (a[2] != b[2]) return a[2] < b[2];
        return a[0] < b[0];
    }

    /** Where the next round of a kind comes from (card 3.2): the turret's own stores first, then the vehicle's containers. */
    public static final int SRC_NONE = 0, SRC_TURRET = 1, SRC_SHIP = 2;

    public static int source(int inTurret, int aboard) {
        if (inTurret > 0) return SRC_TURRET;
        return aboard > 0 ? SRC_SHIP : SRC_NONE;
    }

    /** {ap, he, carts} of the turret's stores plus the vehicle's (the sight's counts, the ammo key's choice). */
    public static int[] total(int[] turret, int[] ship) {
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) out[i] = (turret == null ? 0 : turret[i]) + (ship == null ? 0 : ship[i]);
        return out;
    }

    /** Rounds that left an autocannon between two reads of its monotonic counter (a reloaded block entity starts at 0: none). */
    public static long shotsBetween(long before, long now) {
        return now >= before ? now - before : 0;
    }
}
