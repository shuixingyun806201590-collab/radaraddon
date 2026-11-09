package com.yourname.radaraddon.campaign.soldier;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * SOLDIER-2b (user 11-09 "加上巡逻"; waypoint patrols with a pause at each point, the usual stealth-game pattern - research note):
 * a squad with nothing to fight walks a loop through its sector: four points on a ring round the sector's seed, and a point
 * part way toward each neighbouring sector the enemy holds, in angle order so the loop does not cross itself. The squad waits
 * {@link #PAUSE} ticks at each point once most of it has arrived, and moves on after {@link #GIVE_UP} ticks regardless. Pure
 * Java, top-level.
 */
public final class SoldierPatrol {
    public static final double RING = 12, TOWARD = 0.45, ARRIVE = 5;
    public static final int[] PAUSE = {60, 120};
    public static final int GIVE_UP = 800;

    private SoldierPatrol() {}

    /** The loop {x, z} for a sector seeded at (cx, cz) with enemy-held neighbours at nx/nz. */
    public static List<double[]> route(double cx, double cz, double[] nx, double[] nz, Random rng) {
        List<double[]> pts = new ArrayList<>();
        double a0 = rng.nextDouble() * Math.PI / 2;
        for (int i = 0; i < 4; i++) {
            double a = a0 + i * Math.PI / 2;
            pts.add(new double[]{cx + Math.cos(a) * RING, cz + Math.sin(a) * RING});
        }
        for (int i = 0; i < nx.length; i++) pts.add(new double[]{cx + (nx[i] - cx) * TOWARD, cz + (nz[i] - cz) * TOWARD});
        pts.sort((p, q) -> Double.compare(Math.atan2(p[1] - cz, p[0] - cx), Math.atan2(q[1] - cz, q[0] - cx)));
        return pts;
    }

    /** Most of the squad (at least half, rounded up) stands within ARRIVE of the point. */
    public static boolean arrived(double px, double pz, double[] xs, double[] zs) {
        int n = xs.length, in = 0;
        for (int i = 0; i < n; i++) if (Math.hypot(xs[i] - px, zs[i] - pz) <= ARRIVE + 2) in++;
        return n > 0 && in * 2 >= n;
    }
}
