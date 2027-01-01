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

    /**
     * Reallocate complete sibling groups rather than increasing ring radii. One rear group of
     * four tiles pays for one forward split at the same resolution. Every tier keeps exactly
     * its old count and atlas footprint, the quadtree cut stays complete, and no parent and
     * child can coexist. Only the numeric planner worker allocates these bounded arrays.
     */
    static long[] promote(long[] keys, int from, int top, double x, double z, double vx, double vz) {
        if (keys.length < 5 || Math.hypot(vx,vz) < DhGroundCover.FLIGHT_SPEED) return keys;
        LongOpenHashSet cut = new LongOpenHashSet(keys);
        long[] donors = new long[keys.length], targets = new long[keys.length], current = keys.clone();
        boolean changed = false;
        for (int round = 0; round < 2; round++) {
            // Finer exchanges first, so each original leaf is split at most once per round.
            int limit = Math.min(4,top);
            for (int tier = from+1; tier <= limit; tier++) {
                int dn = 0, tn = 0, n = 0;
                var it = cut.iterator();
                while (it.hasNext()) {
                    long k = it.nextLong();
                    int t = DhGroundTile.keyTier(k);
                    if (t != tier && t != tier-1) continue;
                    long p = t == tier ? k : DhGroundTile.parent(k);
                    double dx = DhGroundTile.centre(tier,DhGroundTile.keyX(p)) - x;
                    double dz = DhGroundTile.centre(tier,DhGroundTile.keyZ(p)) - z;
                    double d2 = dx*dx+dz*dz;
                    if (t == tier) {
                        if (!DhGroundCover.cone(dx,dz,vx,vz)) continue;
                        if (round == 1 && (dx*vx+dz*vz)*(dx*vx+dz*vz) < .94*d2*(vx*vx+vz*vz)) continue;
                        current[n] = p;
                        targets[tn++] = ((long)d2 << 32) | n++;
                    } else {
                        if (k != DhGroundTile.child(p,0) || dx*vx+dz*vz >= 0) continue;
                        double near = Math.max(144, DhGroundTile.size(tier)*1.25);
                        if (d2 < near*near || !cut.contains(DhGroundTile.child(p,1)) ||
                                !cut.contains(DhGroundTile.child(p,2)) || !cut.contains(DhGroundTile.child(p,3))) continue;
                        current[n] = p;
                        donors[dn++] = (Math.min(0x7fffffffL,(long)d2) << 32) | n++;
                    }
                }
                java.util.Arrays.sort(donors,0,dn);
                java.util.Arrays.sort(targets,0,tn);
                for (int k=0; k<Math.min(tn,dn); k++) {
                    long old = current[(int)donors[dn-1-k]], target = current[(int)targets[k]];
                    cut.remove(target);
                    cut.add(old);
                    for (int q=0; q<4; q++) {
                        cut.remove(DhGroundTile.child(old,q));
                        cut.add(DhGroundTile.child(target,q));
                    }
                    changed = true;
                }
            }
        }
        return changed ? cut.toLongArray() : keys;
    }

    static Plan build(double x, double y, double z, double vx, double vz, long sampled,
                      int from, int top, int cells, boolean quota, Plan previous, LongOpenHashSet have) {
        boolean exact = previous != null && previous.x == x && previous.z == z &&
                previous.from == from && previous.top == top && previous.cells == cells && previous.vx == vx && previous.vz == vz;
        double[] radius = DhGroundRings.radii(top + 1, from, cells);
        long[] keys = exact ? previous.keys : DhGroundRings.tiers(x,z,radius);
        if (!exact && Math.hypot(vx,vz) >= DhGroundCover.FLIGHT_SPEED && from <= 2)
            keys = promote(keys,from,top,x,z,vx,vz);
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
