package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8 (D7): squads and the per-town cap. A squad is 4-6 (the director's infantry order): one MG, a marksman from five up,
 * a shoulder SAM when a player is flying (in a rifleman's place), riflemen for the rest. At most {@link #CAP} soldiers alive in a
 * town at once; an order that does not fit is trimmed, and the director is told infantry is not available while a whole squad
 * would not fit. Members spread round the squad's point so they do not stand in one block. Pure Java, top-level.
 */
public final class SoldierSquads {
    public static final int CAP = 24, MIN = 4, MAX = 6;
    /** Spacing between squad members' points (blocks). */
    public static final double SPREAD = 3.0;

    private SoldierSquads() {}

    /**
     * Squad size for the director's count with `players` in town: 4..6 and at most 3 + players (one player meets squads of four,
     * which alone cannot block a capture - five enemies do - as the tank garrison scales 1 + n).
     */
    public static int size(int count, int players) {
        return Math.max(MIN, Math.min(Math.min(MAX, count), 3 + Math.max(1, players)));
    }

    /** Kinds of a squad of n (clamped to 4..6). */
    public static int[] compose(int n, boolean playersFlying) {
        return compose(n, playersFlying, false);
    }

    /**
     * SOLDIER-3: as above, and when a player in town rides a ground / surface VS vehicle, one rifleman carries an RPG instead
     * (the last place before the shoulder SAM's).
     */
    public static int[] compose(int n, boolean playersFlying, boolean playersInVehicles) {
        int[] k = composeBase(n, playersFlying);
        if (playersInVehicles) {
            int at = playersFlying ? k.length - 2 : k.length - 1;
            if (at >= 1 && k[at] == SoldierKind.RIFLE) k[at] = SoldierKind.RPG;
        }
        return k;
    }

    private static int[] composeBase(int n, boolean playersFlying) {
        n = Math.max(MIN, Math.min(MAX, n));
        int[] k = new int[n];
        for (int i = 0; i < n; i++) k[i] = SoldierKind.RIFLE;
        k[0] = SoldierKind.LMG;
        if (n >= 5) k[1] = SoldierKind.SNIPER;
        if (playersFlying) k[n - 1] = SoldierKind.VERBA;
        return k;
    }

    /** How many more may be spawned in a town that has `alive` now. */
    public static int room(int alive) {
        return Math.max(0, CAP - Math.max(0, alive));
    }

    /** The director may order infantry for this town: a whole squad still fits. */
    public static boolean canOrder(int alive) {
        return room(alive) >= MIN;
    }

    /** Offset {dx, dz} of member i of n round the squad's point: a loose ring, the first (the MG) in the middle. */
    public static double[] offset(int i, int n) {
        if (i <= 0 || n <= 1) return new double[]{0, 0};
        double a = 2 * Math.PI * (i - 1) / Math.max(1, n - 1);
        return new double[]{Math.cos(a) * SPREAD, Math.sin(a) * SPREAD};
    }
}
