package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-3 (user 11-09 RPG soldier against players' VS vehicles): aiming the unguided HE rocket (this mod's
 * FarrocketexplosiontansheEntity, flying as a vanilla arrow: each tick it moves by its velocity, the velocity keeps
 * {@link #DRAG} of itself, then falls {@link #G}). The aim leads the vehicle (velocity in blocks a tick) and lifts for the drop:
 * simulate a shot, see where it passes the target's distance and when, and correct the aim point; a few rounds converge.
 * Pure Java (vectors as double[3]), top-level.
 */
public final class SoldierRocket {
    public static final double SPEED = 3.0, G = 0.05, DRAG = 0.99;
    /** Spread of the rocket (degrees, one sigma): an RPG is no rifle. */
    public static final double SPREAD_DEG = 1.0;
    /** Never fire at a vehicle closer than this (the blast and the backblast). */
    public static final double MIN_RANGE = 10;
    static final int MAX_TICKS = 200;
    /**
     * User 11-09 ("RPG也会打人 但前提是玩家暴露过自己 RPG兵会尝试轰击玩家出现过的最后位置 但是概率也比较小"): an RPG soldier with
     * no vehicle to shoot may put a rocket on the spot a player was last seen - only a sighting (a soldier saw him, not a sound),
     * no older than {@link #SHELL_FRESH} ticks, {@link #MIN_RANGE}..range away, in clear line, with no soldier within
     * {@link #SHELL_CLEAR} blocks of it - and then only with chance {@link #SHELL_CHANCE} each {@link #SHELL_EVERY} ticks.
     */
    public static final int SHELL_FRESH = 160, SHELL_EVERY = 60, SHELL_HOLD = 60;
    public static final double SHELL_CHANCE = 0.12, SHELL_CLEAR = 7;

    /** One chance (every SHELL_EVERY ticks) to shell a player's last seen spot. */
    public static boolean shell(boolean sighting, long age, double dist, double range, boolean clearLine, boolean soldierNear, double roll) {
        return sighting && age >= 0 && age <= SHELL_FRESH && dist >= MIN_RANGE && dist <= range && clearLine && !soldierNear && roll < SHELL_CHANCE;
    }

    private SoldierRocket() {}

    // These two AI kits share the registered collision entity, not player reload or aim.
    public static int reload(int kit){return kit==4?160:120;}
    public static double spread(int kit){return kit==4?.12:.32;}
    public static double reach(int kit){return kit==4?180:90;}

    /** The dedicated RPG entity advances at a fixed distance per game tick.
     * Use its actual per-point velocity, including motion around the VS pivot. */
    public static double[] intercept(double[] from,double[] at,double[] velocity,double speed){
        double[] point=at.clone();
        for(int n=0;n<5;n++){
            double x=point[0]-from[0],y=point[1]-from[1],z=point[2]-from[2];
            double ticks=Math.min(48,Math.sqrt(x*x+y*y+z*z)/speed);
            for(int j=0;j<3;j++)point[j]=at[j]+ticks*velocity[j];
        }
        return point;
    }

    /** Unit launch direction from `from` at a target at `at` moving `vel` blocks a tick. */
    public static double[] aim(double[] from, double[] at, double[] vel) {
        double[] point = at.clone();
        double[] dir = unit(sub(point, from));
        for (int round = 0; round < 6; round++) {
            int t = flightTicks(from, dir, horizontal(sub(point, from)));
            if (t < 0) break;
            double[] future = {at[0] + vel[0] * t, at[1] + vel[1] * t, at[2] + vel[2] * t};
            double[] hit = position(from, dir, t);
            // move the aim point by how far the shot missed the target's future spot
            point = new double[]{point[0] + (future[0] - hit[0]), point[1] + (future[1] - hit[1]), point[2] + (future[2] - hit[2])};
            dir = unit(sub(point, from));
        }
        return dir;
    }

    /** Ticks until a shot along dir has covered `range` blocks horizontally; -1 if it never does (falls short). */
    public static int flightTicks(double[] from, double[] dir, double range) {
        double[] p = from.clone(), v = {dir[0] * SPEED, dir[1] * SPEED, dir[2] * SPEED};
        for (int t = 1; t <= MAX_TICKS; t++) {
            step(p, v);
            if (Math.hypot(p[0] - from[0], p[2] - from[2]) >= range) return t;
        }
        return -1;
    }

    /** Where a shot along dir is after t ticks. */
    public static double[] position(double[] from, double[] dir, int t) {
        double[] p = from.clone(), v = {dir[0] * SPEED, dir[1] * SPEED, dir[2] * SPEED};
        for (int i = 0; i < t; i++) step(p, v);
        return p;
    }

    static void step(double[] p, double[] v) {
        p[0] += v[0];
        p[1] += v[1];
        p[2] += v[2];
        v[0] *= DRAG;
        v[1] *= DRAG;
        v[2] *= DRAG;
        v[1] -= G;
    }

    static double horizontal(double[] d) {
        return Math.hypot(d[0], d[2]);
    }

    static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    static double[] unit(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return l < 1e-12 ? new double[]{0, 0, 1} : new double[]{a[0] / l, a[1] / l, a[2] / l};
    }
}
