package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.util.LinkedHashMap;
import java.util.function.BooleanSupplier;

/** Confined to the single fine builder. The client supplies a fresh instance on every
 * world or material reset. Identical replays get new authority proofs, never old versions.
 * Materials are append-only within an epoch and all used IDs are prepared before dispatch. */
final class DhGroundObjectPageCache {
    private static final int LIMIT = 24 << 20;
    private final LinkedHashMap<Long, Entry> rows = new LinkedHashMap<>(32, .75f, true);
    private record Entry(DhGroundObjectChunk[] chunks, DhGroundObjectQuads.Data data, long cost) {}
    private volatile long bytes, hits, builds;

    DhGroundObjectQuads.Data resolve(DhGroundObjectJob job, BooleanSupplier cancelled) {
        Entry old = rows.get(job.group);
        if (old != null && same(old.chunks, job.chunks)) {
            hits++;
            return old.data;
        }
        var data = DhGroundObjectQuads.bake(job.chunks, job.materials, cancelled);
        builds++;
        if (old != null) { bytes -= old.cost; rows.remove(job.group); }
        long cost = data.bytes() + 512L;
        for (var chunk : job.chunks) if (chunk != null) cost += chunk.estimatedBytes();
        if (cost <= LIMIT && data.bytes() > 0 && !cancelled.getAsBoolean()) {
            while (!rows.isEmpty() && bytes + cost > LIMIT) {
                var it = rows.values().iterator();
                bytes -= it.next().cost;
                it.remove();
            }
            rows.put(job.group, new Entry(job.chunks.clone(), data, cost));
            bytes += cost;
        }
        return data;
    }

    private static boolean same(DhGroundObjectChunk[] a, DhGroundObjectChunk[] b) {
        if (a.length != b.length) return false;
        for (int i = 0; i < b.length; i++)
            if (a[i] != b[i] && (a[i] == null || !a[i].sameContent(b[i]))) return false;
        return true;
    }

    String status() { return " quadCache=" + hits + "/" + builds + " bytes=" + bytes; }
}
