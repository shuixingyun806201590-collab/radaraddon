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
    private static final LongAdder edgeReady = new LongAdder(), edgeReuse = new LongAdder();
    private static final DhGroundObjectAirColumns[] EMPTY = new DhGroundObjectAirColumns[0];
    private static final LinkedHashMap<Long, DhGroundObjectAirEdges> edges = new LinkedHashMap<>();
    private static final LinkedHashMap<Long, Object> building = new LinkedHashMap<>();
    private static boolean active;
    private static long unchanged;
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

    static synchronized void openSea(long key, long revision) {
        DhGroundObjectAirColumns old = chunks.get(key);
        if (old == null || old.revision >= revision) return;
        chunks.remove(key);
        change(key, -1);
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
        if (old == null) {
            change(key, 1);
            return;
        }
        // Revision is current even when no rendered column changed. Never
        // remove a pending invalidation from a different chunk in this page.
        int cx = DhGroundObjectChunk.x(key), cz = DhGroundObjectChunk.z(key);
        for (int d = 6; d <= MAX_DETAIL; d++) {
            long page = pos(d, cx, cz);
            if (!requested.containsKey(page) || dirty.containsKey(page)) continue;
            if (old.sameAt(data, 1 << (d - 6))) unchanged++;
            else dirty.put(page, tick + 6);
        }
    }

    static synchronized void clear() {
        epoch = new Object();
        for (long p : counts.keySet()) if (requested.containsKey(p)) dirty.put(p, tick);
        edges.clear(); building.clear();
        counts.clear();
        chunks.clear();
        unchanged = 0;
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
        return tick(level, bottom, px, pz, false, true);
    }

    static synchronized boolean tick(Object level, int bottom, double px, double pz, boolean limited, boolean enabled) {
        active = enabled;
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

    // DH reloads a page on edits. Never use or re-publish its old borders after the notification.
    public static synchronized void invalidate(Object owner, long page) {
        if (owner != tree) return;
        edges.remove(page);
        building.remove(page);
    }

    private static synchronized void remember(long page, Object ticket, DhGroundObjectAirEdges copy) {
        if (building.get(page) != ticket) return;
        building.remove(page);
        if (copy == null) return;
        edges.put(page, copy);
        while (edges.size() > DhGroundObjectAirEdges.MAX_COUNT) edges.remove(edges.keySet().iterator().next());
    }

    // A center needs every column. For each neighbour DH consumes just the shared border.
    public static CompletableFuture<?> supply(Object section, long center, Object direction, CompletableFuture<?> original) {
        if (failed || (center & 127) < 6 || (center & 127) > MAX_DETAIL) return null;
        try {
            final Object session, ticket;
            final long page;
            final int bottom, edge = DhGroundObjectAirEdges.direction(direction);
            if (edge < -1) return null;
            final DhGroundObjectAirColumns[] snapshot;
            final DhGroundObjectAirAccess api;
            final DhGroundObjectAirEdges nativeEdge;
            synchronized (DhGroundObjectAirBridge.class) {
                if (access == null) access = new DhGroundObjectAirAccess();
                api = access;
                if (!active || world == null || api.unwrap.invoke(api.wrapper.get(section)) != world) return null;
                Object owner = api.tree.get(section);
                if (owner != tree) {
                    tree = owner; dirty.clear(); requested.clear();
                    edges.clear(); building.clear(); epoch = new Object();
                }
                if (edge < 0) {
                    requested.put(center, true);
                    if (requested.size() > 8192) {
                        long oldest = requested.keySet().iterator().next();
                        requested.remove(oldest);
                        dirty.remove(oldest);
                    }
                }
                page = edge < 0 ? center : (long) api.adjacent.invoke(null, center, direction);
                int width = 1 << ((int) (page & 127) - 4);
                int count = counts.getOrDefault(page, 0);
                if (edge < 0 && original == null) {
                    edges.remove(page);
                    building.remove(page);
                    if (count != width * width) return null;
                }
                var cached = edge >= 0 && original == null ? edges.get(page) : null;
                if (cached != null && System.nanoTime() - cached.created > 2_000_000_000L) {
                    edges.remove(page);
                    cached = null;
                }
                nativeEdge = cached;
                if (edge >= 0 && cached == null && (count == 0 || (original == null && count < width))) return null;
                int cx = (int) (page << 28 >> 36) * width, cz = (int) (page >> 36) * width;
                snapshot = count == 0 ? EMPTY : new DhGroundObjectAirColumns[edge < 0 ? width * width : width];
                boolean any = false;
                for (int i = 0; i < snapshot.length; i++) {
                    int cell = DhGroundObjectAirEdges.index(edge, i, width);
                    var data = chunks.get(DhGroundObjectChunk.key(cx + cell / width, cz + cell % width));
                    if (original == null && cached == null && (data == null || data.revision == 0)) return null;
                    snapshot[i] = data;
                    any |= data != null;
                }
                if (edge >= 0 && cached == null && !any) return null;
                ticket = original != null && edge < 0 ? new Object() : null;
                if (ticket != null) {
                    building.put(page, ticket);
                    if (building.size() > 256) building.remove(building.keySet().iterator().next());
                }
                session = epoch;
                bottom = minY;
            }
            if (original != null)
                return original.thenApply(source -> render(api, session, source, page, bottom, snapshot, edge, null, ticket, false));
            Executor pool = api.pool();
            if (pool != null) return CompletableFuture.supplyAsync(
                    () -> render(api, session, null, page, bottom, snapshot, edge, nativeEdge, null, true), pool);
        } catch (RejectedExecutionException stopping) {
            return null;
        } catch (ReflectiveOperationException | RuntimeException e) { fail(e); }
        return null;
    }

    private static Object render(DhGroundObjectAirAccess api, Object session, Object source, long page, int bottom,
            DhGroundObjectAirColumns[] snapshot, int edge, DhGroundObjectAirEdges cached, Object ticket, boolean full) {
        if (epoch != session) return source;
        try {
            // Copy native data before applying our overlay; the current overlay always wins on replay.
            if (ticket != null) remember(page, ticket, api.borders(source, bottom));
            if (snapshot.length == 0 && cached == null) return source;
            Object result = api.fill(source, page, bottom, snapshot, edge, cached);
            if (edge >= 0 && full) (cached == null ? edgeReady : edgeReuse).increment();
            else (full ? direct : merged).increment();
            return result;
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return source;
        }
    }

    public static synchronized Comparator<Object> order(Object owner, Comparator<Object> base) {
        double speed = Math.hypot(vx, vz);
        if (!active || tree != owner || speed < .5) return base;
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
                if (rx * rx + rz * rz <= 160 * 160) return 0;
                // Native DH pages can already have roads even before any server packets arrive.
                if (along > 0 && along < 1024 && Math.abs(dx * rz - dz * rx) <= 64 + along * .35) return 1;
            } catch (IllegalAccessException e) { fail(e); }
            return 2;
        })).thenComparing(base);
    }

    static synchronized String status() {
        return "; DH columns " + (failed ? "failed" : tree == null ? "idle" : chunks.size())
                + " direct/merged " + direct.sum() + "/" + merged.sum() + " pending " + dirty.size() + " unchanged=" + unchanged
                + " edge/reuse " + edgeReady.sum() + "/" + edgeReuse.sum();
    }
}
