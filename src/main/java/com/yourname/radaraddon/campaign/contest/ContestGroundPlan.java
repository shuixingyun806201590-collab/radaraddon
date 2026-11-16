package com.yourname.radaraddon.campaign.contest;

/**
 * CZ-G (user 11-15: "把坦克和步兵接到据点争夺里面 大概是从据点连接的公路上刷出来"): the rules of a stronghold's ground counterattack -
 * how many T-72s and infantry squads a wave keeps coming, their cooldowns, the group / platoon / soldier keys they run under, and where
 * on a road that leads to the stronghold's node they come in. Pure Java (no Minecraft types), top-level; the game side is
 * CampaignContestGround. docs/ai/tasks/2026-11-15-czg-contest-ground.md.
 */
public final class ContestGroundPlan {
    /** T-72s / infantry squads a wave keeps in the field at once (waves 1..5); a failed side mission adds a tank. */
    public static final int[] TANKS = {1, 2, 2, 3, 3}, SQUADS = {1, 1, 2, 2, 3};
    /** Seconds: a tank's cooldown after it is lost (minus CD_STEP a wave past the first, at least TANK_CD_MIN); a squad's after it is broken. */
    public static final int TANK_CD = 180, CD_STEP = 15, TANK_CD_MIN = 60, SQUAD_CD = 90;
    /** The fast test pace divides the cooldowns by FAST_DIV (at least FAST_MIN seconds). */
    public static final int FAST_DIV = 4, FAST_MIN = 10;
    /** A squad counts as broken below this many soldiers alive. */
    public static final int SQUAD_MIN_ALIVE = 2;
    /**
     * Campaign group of a site's counterattack T-72s: -(GROUP_BASE + site). ≤ -1000, so the stronghold rules apply (no campaign caps, no
     * node upkeep, no lost-contact), clear of the site's aircraft -(1000 + site) and of the town defenders -(2000 + town) (SiegeTankPlan).
     */
    public static final int GROUP_BASE = 3000, SITES = 16000;
    /** Platoon key of a site's counterattack tanks: -(KEY_BASE + site), far from node ids 0..15 and the town defenders' keys (≥ -1123). */
    public static final int KEY_BASE = 20000;
    /** Soldier "town" key of a site's infantry: SOLDIER_BASE + site, clear of the town slots 0..15 (SiegeInfantry, SiegeSightings). */
    public static final int SOLDIER_BASE = 1000;
    /**
     * Metres along the road from the node: a tank comes in at TANK_ROAD (the road's far end when shorter), never nearer than TANK_ROAD_MIN,
     * and nowhere within TANK_PLAYER_GAP of a player; candidates every TANK_STEP. Infantry tries from SQUAD_ROAD in to SQUAD_ROAD_MIN every
     * SQUAD_STEP (the game side keeps the first point in a loaded chunk, on standable ground, out of the players' faces but near one).
     */
    public static final double TANK_ROAD = 700, TANK_ROAD_MIN = 200, TANK_PLAYER_GAP = 250, TANK_STEP = 10;
    public static final double SQUAD_ROAD = 260, SQUAD_ROAD_MIN = 60, SQUAD_STEP = 4;
    /** A platoon's goal follows its player once he has moved this far from it (as the town defenders, SiegeTankGoal.RETARGET). */
    public static final double RETARGET = 12.0;

    private ContestGroundPlan() {}

    private static int wave(int wave) {
        return Math.max(1, Math.min(TANKS.length, wave));
    }

    public static int tankCap(int wave, int failures) {
        return TANKS[wave(wave) - 1] + (failures > 0 ? 1 : 0);
    }

    public static int squadCap(int wave) {
        return SQUADS[wave(wave) - 1];
    }

    /** Ticks a lost tank's slot waits in wave `wave`. */
    public static long tankCooldown(int wave, boolean fast) {
        long sec = Math.max(TANK_CD_MIN, TANK_CD - (long) CD_STEP * (wave(wave) - 1));
        return ticks(sec, fast);
    }

    /** Ticks a broken squad's slot waits. */
    public static long squadCooldown(boolean fast) {
        return ticks(SQUAD_CD, fast);
    }

    private static long ticks(long sec, boolean fast) {
        return (fast ? Math.max(FAST_MIN, sec / FAST_DIV) : sec) * 20L;
    }

    public static int group(int site) {
        return -(GROUP_BASE + site);
    }

    public static boolean contestGroup(int group) {
        return group <= -GROUP_BASE && group > -GROUP_BASE - SITES;
    }

    /** The site of a counterattack group, -1 for any other group. */
    public static int siteOf(int group) {
        return contestGroup(group) ? -group - GROUP_BASE : -1;
    }

    public static int key(int site) {
        return -(KEY_BASE + site);
    }

    public static boolean contestKey(int key) {
        return key <= -KEY_BASE && key > -KEY_BASE - SITES;
    }

    public static int soldierKey(int site) {
        return SOLDIER_BASE + site;
    }

    public static boolean isSoldierKey(int town) {
        return town >= SOLDIER_BASE && town < SOLDIER_BASE + SITES;
    }

    /** The site of a soldier key, -1 for a town slot. */
    public static int siteOfSoldier(int town) {
        return isSoldierKey(town) ? town - SOLDIER_BASE : -1;
    }

    /** Which of `roads` roads the next unit takes: turns through them by wave and by how many the site already sent. */
    public static int pickRoad(int roads, int wave, int sent) {
        return roads <= 0 ? -1 : Math.floorMod(wave * 7 + sent, roads);
    }

    /** Whether the centerline (x, z; n samples) starts at the node end (its first sample nearer the node than its last). */
    public static boolean fromStart(int[] x, int[] z, int n, double nodeX, double nodeZ) {
        if (n <= 0) return true;
        return Math.hypot(x[0] - nodeX, z[0] - nodeZ) <= Math.hypot(x[n - 1] - nodeX, z[n - 1] - nodeZ);
    }

    /**
     * Road distance of each sample from the node end (out[i] for sample i in the centerline's own order); the length is the largest.
     */
    public static double[] along(int[] x, int[] z, int n, boolean fromStart) {
        double[] out = new double[n];
        if (n == 0) return out;
        int first = fromStart ? 0 : n - 1, step = fromStart ? 1 : -1;
        double s = 0;
        out[first] = 0;
        for (int k = 1; k < n; k++) {
            int i = first + step * k, j = i - step;
            s += Math.hypot(x[i] - x[j], z[i] - z[j]);
            out[i] = s;
        }
        return out;
    }

    /** The sample nearest road distance `dist` from the node end. */
    public static int at(double[] along, double dist) {
        int best = -1;
        double bd = Double.POSITIVE_INFINITY;
        for (int i = 0; i < along.length; i++) {
            double e = Math.abs(along[i] - dist);
            if (e < bd) {
                bd = e;
                best = i;
            }
        }
        return best;
    }

    /**
     * Where a tank comes in on this road: the sample at TANK_ROAD (the far end when the road is shorter), then farther out, then nearer
     * in down to TANK_ROAD_MIN, every TANK_STEP, the first with no player (px, pz; np) within TANK_PLAYER_GAP; -1 none (the road is
     * shorter than TANK_ROAD_MIN, or players stand all along it).
     */
    public static int tankSpot(int[] x, int[] z, int n, double nodeX, double nodeZ, double[] px, double[] pz, int np) {
        if (n < 2) return -1;
        double[] s = along(x, z, n, fromStart(x, z, n, nodeX, nodeZ));
        double len = 0;
        for (double v : s) len = Math.max(len, v);
        if (len < TANK_ROAD_MIN) return -1;
        double start = Math.min(TANK_ROAD, len);
        for (double d = start; d <= len + 1e-9; d += TANK_STEP) {
            int i = at(s, d);
            if (clear(x[i], z[i], px, pz, np, TANK_PLAYER_GAP)) return i;
        }
        for (double d = start - TANK_STEP; d >= TANK_ROAD_MIN - 1e-9; d -= TANK_STEP) {
            int i = at(s, d);
            if (clear(x[i], z[i], px, pz, np, TANK_PLAYER_GAP)) return i;
        }
        return -1;
    }

    /** Samples an infantry squad may come in at on this road, best first: from SQUAD_ROAD (or the far end) in to SQUAD_ROAD_MIN. */
    public static int[] squadSpots(int[] x, int[] z, int n, double nodeX, double nodeZ) {
        if (n < 2) return new int[0];
        double[] s = along(x, z, n, fromStart(x, z, n, nodeX, nodeZ));
        double len = 0;
        for (double v : s) len = Math.max(len, v);
        double start = Math.min(SQUAD_ROAD, len);
        if (start < SQUAD_ROAD_MIN) return new int[0];
        int count = (int) Math.floor((start - SQUAD_ROAD_MIN) / SQUAD_STEP) + 1;
        int[] out = new int[count];
        int k = 0, last = -1;
        for (int c = 0; c < count; c++) {
            int i = at(s, start - c * SQUAD_STEP);
            if (i == last) continue;
            out[k++] = i;
            last = i;
        }
        return java.util.Arrays.copyOf(out, k);
    }

    private static boolean clear(double x, double z, double[] px, double[] pz, int np, double gap) {
        for (int i = 0; i < np; i++) if (Math.hypot(px[i] - x, pz[i] - z) < gap) return false;
        return true;
    }

    /**
     * A counterattack platoon's goal: the player in the stronghold (px, pz; np) nearest its lead (lx, lz), kept until he moves RETARGET from
     * the old goal (oldX, oldZ: NaN none); with nobody in the stronghold, its centre (cx, cz). Returns {x, z, index of the player or -1}.
     */
    public static double[] goal(double lx, double lz, double[] px, double[] pz, int np, double cx, double cz, double oldX, double oldZ) {
        int best = -1;
        double bd = Double.POSITIVE_INFINITY;
        for (int i = 0; i < np; i++) {
            double d = Math.hypot(px[i] - lx, pz[i] - lz);
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        if (best < 0) return new double[] {cx, cz, -1};
        boolean keep = !Double.isNaN(oldX) && !Double.isNaN(oldZ) && Math.hypot(px[best] - oldX, pz[best] - oldZ) <= RETARGET
                && Math.hypot(oldX - cx, oldZ - cz) > 1.0;
        return keep ? new double[] {oldX, oldZ, best} : new double[] {px[best], pz[best], best};
    }
}
