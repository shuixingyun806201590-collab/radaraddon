package com.yourname.radaraddon.campaign.city;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A bounded, whole connected lava pond. The caller supplies only the city's landscape and loaded blocks. */
public final class CityPondSafety {
    public static final int NONE = 0, WATER = 1, LAVA = 2, OTHER = 3;
    public static final int MAX_BLOCKS = 1024, MAX_REACH = 32, MAX_DEPTH = 16;
    private static final int[][] NEIGHBOURS = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};

    private CityPondSafety() {}

    /** No writes and no chunk loading. Flowing/source lava, the bottom and connected side pockets are one component. */
    public static CityPond inspect(CityPondWorld world, CityPondPos seed) {
        ArrayDeque<CityPondPos> todo = new ArrayDeque<>();
        Set<CityPondPos> seen = new HashSet<>();
        List<CityPondPos> lava = new ArrayList<>();
        todo.add(seed);
        while (!todo.isEmpty()) {
            CityPondPos p = todo.removeFirst();
            if (!seen.add(p)) continue;
            if (!world.loaded(p)) return refused(CityPondStatus.UNLOADED);
            int kind = world.fluid(p);
            if (kind == OTHER) return refused(CityPondStatus.OTHER_FLUID);
            if (kind != LAVA) continue;
            if (!world.inside(p) || Math.abs((long) p.x() - seed.x()) > MAX_REACH
                    || Math.abs((long) p.z() - seed.z()) > MAX_REACH
                    || p.y() < seed.y() - MAX_DEPTH || p.y() > seed.y() + 4) return refused(CityPondStatus.OUTSIDE);
            if (!world.editable(p)) return refused(CityPondStatus.PROTECTED);
            if (lava.size() == MAX_BLOCKS) return refused(CityPondStatus.TOO_LARGE);
            lava.add(p);
            for (int[] d : NEIGHBOURS) todo.addLast(new CityPondPos(p.x() + d[0], p.y() + d[1], p.z() + d[2]));
        }
        return new CityPond(lava.isEmpty() ? CityPondStatus.NO_LAVA : CityPondStatus.READY, lava);
    }

    private static CityPond refused(CityPondStatus status) { return new CityPond(status, List.of()); }

    /** Fill-only fallback for larger city ponds. The caller orders bottom first; each actual write counts against its budget. */
    public static CityPondFillResult fill(CityPondWorld world, CityPond pond, int next, int budget) {
        if (pond.status() != CityPondStatus.READY) return new CityPondFillResult(pond.status(), 0, next, true);
        if (next < 0 || next > pond.blocks().size()) throw new IllegalArgumentException("Bad pond fill cursor");
        int writes = 0;
        while (next < pond.blocks().size() && writes < Math.max(0, budget)) {
            CityPondPos p = pond.blocks().get(next);
            if (!world.loaded(p)) return new CityPondFillResult(CityPondStatus.UNLOADED, writes, next, false);
            if (world.fluid(p) != LAVA) { next++; continue; } // someone changed it while the fill was pending; leave their block
            if (!world.inside(p) || !world.editable(p)) return new CityPondFillResult(CityPondStatus.PROTECTED, writes, next, true);
            if (!world.seal(p)) return new CityPondFillResult(CityPondStatus.WRITE_FAILED, writes, next, true);
            next++; writes++;
        }
        return new CityPondFillResult(CityPondStatus.READY, writes, next, next == pond.blocks().size());
    }

    /**
     * Commit on the same server thread after inspect. First remove every lava cell with dirt, then put in water: no water is
     * introduced beside the unconverted bottom/source, and a failed write leaves a safe filled portion, not a water/lava mix.
     * The explicit command permits at most 2048 writes. Automatic building admits only 64 lava blocks and only when both passes
     * fit its remaining configured tick budget. No fluid ticks can interleave these loops.
     */
    public static CityPondApplied apply(CityPondWorld world, CityPond pond) {
        if (pond.status() != CityPondStatus.READY) return new CityPondApplied(pond.status(), 0, 0);
        for (CityPondPos p : pond.blocks()) {
            if (!world.loaded(p) || !world.inside(p) || !world.editable(p) || world.fluid(p) != LAVA)
                return new CityPondApplied(CityPondStatus.CHANGED, 0, 0);
        }
        int writes = 0, watered = 0;
        for (CityPondPos p : pond.blocks()) {
            if (!world.seal(p)) return new CityPondApplied(CityPondStatus.WRITE_FAILED, writes, 0);
            writes++;
        }
        for (CityPondPos p : pond.blocks()) {
            if (!world.water(p)) return new CityPondApplied(CityPondStatus.WRITE_FAILED, writes, watered);
            writes++;
            watered++;
        }
        return new CityPondApplied(CityPondStatus.READY, writes, watered);
    }
}
