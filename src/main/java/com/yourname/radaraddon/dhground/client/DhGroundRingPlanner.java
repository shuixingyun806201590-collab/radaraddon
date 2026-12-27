package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundCover;
import com.yourname.radaraddon.dhground.DhGroundRings;
import com.yourname.radaraddon.dhground.DhGroundTile;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * One numeric request at a time. The client keeps the previous cut until publication.
 * The executor never owns a level, GPU object, or mutable client map. A forgotten
 * world's one outstanding job may finish, but its future can never publish again.
 */
final class DhGroundRingPlanner {
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1), job -> {
                Thread t = new Thread(job, "radaraddon-ground-rings");
                t.setDaemon(true);
                t.setPriority(Thread.NORM_PRIORITY - 1);
                return t;
            });
    private CompletableFuture<Plan> pending;
    private boolean obsolete;

    /** Arrays and primitive sets are constructed on the worker and never subsequently mutated. */
    record Plan(double x, double y, double z, double vx, double vz, long sampled,
                int from, int top, int cells, boolean quota, long[] keys, long[] order,
                long[] horizon, LongOpenHashSet wanted, LongOpenHashSet split) {}

    boolean busy() { return pending != null; }
    boolean ready() { return busy() && pending.isDone(); }
    void invalidate() { obsolete = busy(); }
    Plan poll() {
        if (!ready()) return null;
        CompletableFuture<Plan> job = pending;
        pending = null;
        return obsolete ? null : job.getNow(null);
    }

    void submit(double x, double y, double z, double vx, double vz, long sampled,
                int from, int top, int cells, boolean quota, Plan previous, LongOpenHashSet have) {
        if (busy()) return;
        obsolete = false;
        pending = CompletableFuture.supplyAsync(
                () -> build(x,y,z,vx,vz,sampled,from,top,cells,quota,previous,have), worker);
    }

    static Plan build(double x, double y, double z, double vx, double vz, long sampled,
                      int from, int top, int cells, boolean quota, Plan previous, LongOpenHashSet have) {
        boolean exact = previous != null && previous.x == x && previous.z == z &&
                previous.from == from && previous.top == top && previous.cells == cells;
        double[] radius = DhGroundRings.radii(top + 1, from, cells);
        long[] keys = exact ? previous.keys : DhGroundRings.tiers(x,z,radius);
        boolean same = previous != null && previous.top == top && previous.keys.length == keys.length;
        if (same && !exact) {
            for (long k : keys) if (!previous.wanted.contains(k)) { same = false; break; }
        }
        LongOpenHashSet wanted = same ? previous.wanted : new LongOpenHashSet(keys);
        LongOpenHashSet split = same ? previous.split : new LongOpenHashSet(keys.length / 2);
        if (!same) {
            for (long key : keys) {
                for (long p = DhGroundTile.parent(key); p != DhGroundTile.NONE_KEY
                        && DhGroundTile.keyTier(p) <= top && split.add(p); p = DhGroundTile.parent(p)) {}
            }
        }
        double speed = Math.hypot(vx, vz), reach = radius[Math.min(top, from + 2)];
        double lead = speed < 1 ? 0 : Math.min(3.0, reach / speed);
        long[] order = exact && vx == previous.vx && vz == previous.vz ? previous.order :
                DhGroundCover.byWay(keys, x, z, vx, vz, lead, from + 1);
        long[] horizon;
        if (same && previous.quota == quota) horizon = previous.horizon;
        else {
            long[] preview = DhGroundHorizon.horizon(x, z, from, top, cells, quota);
            horizon = preview.length == 0 ? preview :
                    DhGroundCover.uncovered(preview, wanted, split, have::contains);
        }
        return new Plan(x,y,z,vx,vz,sampled,from,top,cells,quota,keys,order,horizon,wanted,split);
    }
}
