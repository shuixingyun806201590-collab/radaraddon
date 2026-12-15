package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.LongAdder;

/** Session-local render data only. DH owns every returned source and all GPU work. */
public final class DhGroundObjectAirBridge {
    private static final int MAX_CHUNKS = 3072, MAX_DETAIL = 10;
    private static final Long2ObjectLinkedOpenHashMap<DhGroundObjectAirColumns> chunks = new Long2ObjectLinkedOpenHashMap<>();
    private static final LinkedHashMap<Long, Boolean> requested = new LinkedHashMap<>(256, .75f, true);
    private static final Map<Long, Integer> counts = new HashMap<>();
    private static final LinkedHashMap<Long, Integer> dirty = new LinkedHashMap<>();
    private static final LongAdder direct = new LongAdder(), merged = new LongAdder();
    private static volatile DhGroundObjectAirAccess access;
    private static volatile boolean failed;
    private static volatile Object epoch = new Object();
    private static Object world, tree;
    private static int minY, tick;
    private static double x, z, vx, vz;
    private static boolean tracking;
    private DhGroundObjectAirBridge() {}

    static long pos(int detail, int cx, int cz) {
        int shift = detail - 4;
        return (long) detail | ((cx >> shift) & 0xfffffffL) << 8 | ((cz >> shift) & 0xfffffffL) << 36;
    }

    private static void change(long key, int delta) {
        int cx = DhGroundObjectChunk.x(key), cz = DhGroundObjectChunk.z(key);
        for (int d = 6; d <= MAX_DETAIL; d++) {
            long page = pos(d, cx, cz);
            int n = counts.getOrDefault(page, 0) + delta;
            if (n == 0) counts.remove(page); else counts.put(page, n);
            if (requested.containsKey(page)) dirty.putIfAbsent(page, tick + 6);
        }
    }

    static synchronized void put(long key, DhGroundObjectAirColumns data) {
        DhGroundObjectAirColumns old = chunks.get(key);
        if (old != null && old.revision >= data.revision) return;
        if (old == null && chunks.size() >= MAX_CHUNKS) {
            long first = chunks.firstLongKey();
            chunks.removeFirst();
            change(first, -1);
        }
        chunks.putAndMoveToLast(key, data);
        change(key, old == null ? 1 : 0);
    }

    static synchronized void clear() {
        epoch = new Object();
        for (long p : counts.keySet()) if (requested.containsKey(p)) dirty.put(p, tick);
        counts.clear();
        chunks.clear();
        tracking = false;
        vx = vz = 0;
    }

    static synchronized void detach() {
        clear();
        dirty.clear();
        requested.clear();
        tree = world = null;
    }

    static boolean tick(Object level, int bottom, double px, double pz) {
        return tick(level, bottom, px, pz, false);
    }

    static synchronized boolean tick(Object level, int bottom, double px, double pz, boolean limited) {
        if (world != level) {
            detach();
            world = level;
            minY = bottom;
        }
        tick++;
        if (tracking) {
            double dx = px - x, dz = pz - z;
            if (dx * dx + dz * dz > 4096) vx = vz = 0;
            else { vx = vx * .75 + dx * .25; vz = vz * .75 + dz * .25; }
        }
        tracking = level != null;
        x = px; z = pz;
        if (tree != null && !failed) {
            // Each reload includes the four neighbors. Bound fanout and coalesce bursts.
            var it = dirty.entrySet().iterator();
            for (int n = 0; n < (limited ? 1 : 2) && it.hasNext(); n++) {
                var entry = it.next();
                if (entry.getValue() > tick) break;
                try { access.reload.invoke(tree, entry.getKey().longValue()); }
                catch (ReflectiveOperationException e) { fail(e); break; }
                it.remove();
            }
        }
        return level != null && access != null && !failed;
    }

    private static synchronized void fail(Throwable error) {
        if (!failed) System.err.println("[RadarAddon] DH column bridge disabled: " + error);
        failed = true;
        detach();
    }

    // HEAD may bypass conversion only on a complete page. RETURN overlays partial pages after native conversion.
    public static CompletableFuture<?> supply(Object section, long center, Object direction, CompletableFuture<?> original) {
        if (failed || (center & 127) < 6 || (center & 127) > MAX_DETAIL) return null;
        try {
            final Object session;
            final long page;
            final int bottom;
            final DhGroundObjectAirColumns[] snapshot;
            final DhGroundObjectAirAccess api;
            synchronized (DhGroundObjectAirBridge.class) {
                if (access == null) access = new DhGroundObjectAirAccess();
                api = access;
                if (world == null || api.unwrap.invoke(api.wrapper.get(section)) != world) return null;
                Object owner = api.tree.get(section);
                if (owner != tree) { tree = owner; dirty.clear(); requested.clear(); }
                if (direction == null) {
                    requested.put(center, true);
                    if (requested.size() > 8192) {
                        long oldest = requested.keySet().iterator().next();
                        requested.remove(oldest);
                        dirty.remove(oldest);
                    }
                }
                page = direction == null ? center : (long) api.adjacent.invoke(null, center, direction);
                int width = 1 << ((int) (page & 127) - 4);
                int count = counts.getOrDefault(page, 0);
                if (count == 0 || (original == null && count != width * width)) return null;
                int cx = (int) (page << 28 >> 36) * width, cz = (int) (page >> 36) * width;
                snapshot = new DhGroundObjectAirColumns[width * width];
                for (int i = 0; i < snapshot.length; i++)
                    snapshot[i] = chunks.get(DhGroundObjectChunk.key(cx + i / width, cz + i % width));
                // Partial exterior previews must never bypass native columns.
                if (original == null)
                    for (var data : snapshot) if (data == null || data.revision == 0) return null;
                session = epoch;
                bottom = minY;
            }
            if (original != null)
                return original.thenApply(source -> render(api, session, source, page, bottom, snapshot, false));
            Executor pool = api.pool();
            // Keep DH's continuations off the tree tick even for a cache hit.
            if (pool != null) return CompletableFuture.supplyAsync(
                    () -> render(api, session, null, page, bottom, snapshot, true), pool);
        } catch (RejectedExecutionException stopping) {
            return null;
        } catch (ReflectiveOperationException | RuntimeException e) { fail(e); }
        return null;
    }

    private static Object render(DhGroundObjectAirAccess api, Object session, Object source, long page, int bottom,
                                 DhGroundObjectAirColumns[] snapshot, boolean full) {
        if (epoch != session) return source;
        try {
            Object result = api.fill(source, page, bottom, snapshot);
            (full ? direct : merged).increment();
            return result;
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return source;
        }
    }

    public static synchronized Comparator<Object> order(Object owner, Comparator<Object> base) {
        double speed = Math.hypot(vx, vz);
        if (tree != owner || speed < .5 || counts.isEmpty()) return base;
        double px = x, pz = z, dx = vx / speed, dz = vz / speed;
        // Freeze each rank for the duration of the sort, even as packets arrive.
        Map<Object, Integer> ranks = new IdentityHashMap<>();
        return Comparator.<Object>comparingInt(s -> ranks.computeIfAbsent(s, item -> {
            try {
                long p = access.position.getLong(item);
                int detail = (int) (p & 127);
                if (detail < 6 || detail > MAX_DETAIL) return 2;
                int size = 1 << detail;
                double rx = ((p << 28 >> 36) + .5) * size - px, rz = ((p >> 36) + .5) * size - pz;
                double along = dx * rx + dz * rz;
                if (rx * rx + rz * rz <= 128 * 128) return 0;
                if (along > 0 && along < 1024 && Math.abs(dx * rz - dz * rx) <= 64 + along * .35) {
                    synchronized (DhGroundObjectAirBridge.class) { if (counts.containsKey(p)) return 1; }
                }
            } catch (IllegalAccessException e) { fail(e); }
            return 2;
        })).thenComparing(base);
    }

    static synchronized String status() {
        return "; DH columns " + (failed ? "failed" : tree == null ? "idle" : chunks.size())
                + " direct/merged " + direct.sum() + "/" + merged.sum() + " pending " + dirty.size();
    }
}
