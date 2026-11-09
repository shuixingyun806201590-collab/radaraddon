package com.yourname.radaraddon.campaign.soldier;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * SOLDIER-2b (user 11-09 "搜索玩家"; after The Last of Us' search map, docs/ai/reference/soldier-ai-research.md): one town's memory
 * of where a player was last known - from a soldier's sighting or a loud sound heard - and the search that spreads from it. The
 * map is a grid of {@link #CELL}-block cells; the searched area grows one ring every {@link #SPREAD} ticks up to {@link #RINGS}
 * rings; cells a soldier comes within {@link #SEEN} blocks of count as searched; each soldier claims a different unsearched cell,
 * nearest first. A sighting starts it afresh; a sound only when nothing fresher is known. After {@link #FORGET} ticks without news
 * the search is over (patrol again). The memory can be wrong (Halo: the player may have slipped away). Pure Java, top-level.
 */
public final class SoldierSearch {
    public static final int CELL = 8, SPREAD = 80, RINGS = 5, FORGET = 1200;
    public static final double SEEN = 5;
    /** A sound only moves the known spot when the last news is older than this (a sighting beats a noise). */
    public static final int SOUND_AFTER = 100;

    public double x, z;
    public long at = Long.MIN_VALUE / 2;
    /** True when the last news was a sighting (false: a sound). */
    public boolean seen;
    private final Set<Long> searched = new HashSet<>();
    private final Map<Integer, Long> claims = new HashMap<>();

    public void sighting(double x, double z, long now) {
        set(x, z, now, true);
    }

    /** A loud sound at (x, z): taken when nothing fresher is known. True when it moved the search. */
    public boolean heard(double x, double z, long now) {
        if (now - at < SOUND_AFTER) return false;
        set(x, z, now, false);
        return true;
    }

    private void set(double x, double z, long now, boolean seen) {
        this.x = x;
        this.z = z;
        this.at = now;
        this.seen = seen;
        searched.clear();
        claims.clear();
    }

    public boolean active(long now) {
        return now - at <= FORGET;
    }

    /** Rings of cells round the known spot open for searching now (0 = just its own cell). */
    public int ring(long now) {
        return (int) Math.max(0, Math.min(RINGS, (now - at) / SPREAD));
    }

    /** A soldier at (x, z): the cells within SEEN of it are searched. */
    public void visit(double px, double pz) {
        int cx = cell(px), cz = cell(pz);
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                double mx = (cx + dx + .5) * CELL, mz = (cz + dz + .5) * CELL;
                if (Math.hypot(mx - px, mz - pz) <= SEEN + CELL * 0.5) searched.add(key(cx + dx, cz + dz));
            }
    }

    public boolean searched(double px, double pz) {
        return searched.contains(key(cell(px), cell(pz)));
    }

    /**
     * The next spot for soldier `who` at (px, pz): its claimed cell if still unsearched, else the nearest unsearched, unclaimed
     * cell within the open rings ({x, z} cell centre); null when the open area is all searched or the search is over.
     */
    public double[] assign(int who, double px, double pz, long now) {
        if (!active(now)) return null;
        Long mine = claims.get(who);
        if (mine != null && !searched.contains(mine)) return centre(mine);
        claims.remove(who);
        int r = ring(now), ox = cell(x), oz = cell(z);
        long best = 0;
        double bestD = Double.MAX_VALUE;
        boolean found = false;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                long k = key(ox + dx, oz + dz);
                if (searched.contains(k) || claims.containsValue(k)) continue;
                double[] c = centre(k);
                double d = Math.hypot(c[0] - px, c[1] - pz) + 0.5 * Math.hypot(c[0] - x, c[1] - z);
                if (d < bestD) { bestD = d; best = k; found = true; }
            }
        if (!found) return null;
        claims.put(who, best);
        return centre(best);
    }

    public void release(int who) {
        claims.remove(who);
    }

    static int cell(double v) {
        return (int) Math.floor(v / CELL);
    }

    static long key(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
    }

    static double[] centre(long k) {
        int cx = (int) (k >> 32), cz = (int) k;
        return new double[]{(cx + .5) * CELL, (cz + .5) * CELL};
    }
}
