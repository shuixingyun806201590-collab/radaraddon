package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundCover;
import com.yourname.radaraddon.dhground.DhGroundRings;
import com.yourname.radaraddon.dhground.DhGroundTile;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.LongPredicate;

/**
 * A small, non-overlapping cut of the existing mesh tree. At low FPS the normal
 * fine-first colour queue can leave even the first kilometre empty for a minute.
 * Pick real tiles at lower resolution to fill empty areas. The existing cover
 * algorithm still controls their replacement and GPU lifetime.
 */
final class DhGroundHorizon {
    private long[] order = new long[0];
    private final Map<Long, Integer> ranks = new HashMap<>();
    private final PriorityQueue<Object[]> base = new PriorityQueue<>(64, DhGroundHorizon::compare);
    private final PriorityQueue<Object[]> detail = new PriorityQueue<>(64, DhGroundHorizon::compare);
    private int consecutive, requestRun;

    void reset() {
        order = new long[0];
        ranks.clear();
        base.clear();
        detail.clear();
        consecutive = requestRun = 0;
    }

    void plan(double x, double z, int from, int top, int cells, Set<Long> wanted,
              Set<Long> split, LongPredicate have, boolean enabled) {
        ranks.clear();
        order = new long[0];
        if (enabled && top > from && cells > 16) {
            // About three tiles per side per ring, starting at 256 m at low
            // altitude. Stop at 6 km unless the camera itself is very high.
            int last = Math.min(top, Math.max(from + 1, 6));
            double[] radii = DhGroundRings.radii(last + 1, Math.min(last, from + 2), 12);
            long[] keys = DhGroundRings.tiers(x, z, radii);
            order = DhGroundCover.uncovered(keys, wanted, split, have);
            for (int i = 0; i < order.length; i++) ranks.put(order[i], i);
        }
        if (size() != 0) {
            Object[][] all = new Object[size()][];
            int i = 0;
            for (Object[] e : base) all[i++] = e;
            for (Object[] e : detail) all[i++] = e;
            base.clear();
            detail.clear();
            for (Object[] e : all) add(e, wanted, enabled);
        }
    }

    // Replied tiles still consume worker, colour atlas and render time. Count
    // them until committed, not only until the network response arrives.
    // This is the regular mesh quota, independent of the experimental flight
    // build/upload pacer. A fast frame between two stalls must not reopen the
    // whole backlog.
    static int limit(int allowance, int pending, boolean slow) {
        return Math.min(allowance, Math.max(0, (slow ? 128 : 256) - pending));
    }

    static int requestBudget(int allowance, int pending, int frames, long last, long median,
                             boolean quota, boolean moving) {
        if (!quota) return allowance;
        return limit(allowance, pending, frames < 120 || moving || last >= 50_000_000L || median >= 33_000_000L);
    }

    long[] ask(long[] normal, Set<Long> wanted, Set<Long> split, LongPredicate have,
               LongPredicate pending, int top, int limit) {
        // Keep the ordinary flight order for at least a quarter of the packet.
        // Even a sustained single free slot cannot starve refinement.
        int quota = limit == 1 ? (requestRun >= 3 ? 0 : 1) : limit - (limit + 3) / 4;
        long[] early = null;
        int count = 0;
        for (long key : order) {
            if (count == quota) break;
            if (have.test(key) || pending.test(key)) continue;
            if (early == null) early = new long[quota];
            early[count++] = key;
        }
        requestRun = count != 0 && limit == 1 ? requestRun + 1 : 0;
        if (count == 0) return DhGroundCover.askOrder(normal, wanted, split, have, pending, top, limit);
        if (count == limit) return early;
        // Skip the selected keys only. Entries further down the preview list
        // remain eligible for the ordinary stand-in and detail requests.
        long[] selected = early;
        int n = count;
        long[] rest = DhGroundCover.askOrder(normal, wanted, split, have, k -> {
            if (pending.test(k)) return true;
            for (int i = 0; i < n; i++) if (selected[i] == k) return true;
            return false;
        }, top, limit - count);
        long[] result = Arrays.copyOf(early, count + rest.length);
        System.arraycopy(rest, 0, result, count, rest.length);
        return result;
    }

    // Point coverage by published terrain buffers, independent of view culling,
    // shader depth and the object layer. Negative coordinates use floor division.
    static boolean resident(double x, double z, LongPredicate live) {
        int size = DhGroundTile.size(0);
        long k = DhGroundTile.key(0, (int) Math.floor(x / size), (int) Math.floor(z / size));
        for (; k != DhGroundTile.NONE_KEY; k = DhGroundTile.parent(k)) {
            if (live.test(k)) return true;
        }
        return false;
    }

    private static int compare(Object[] a, Object[] b) {
        int c = Long.compare((Long) a[5], (Long) b[5]);
        return c != 0 ? c : Long.compare((Long) a[6], (Long) b[6]);
    }

    // These are the colour worker's existing result records. Keep arrival order
    // across ring changes, and the original FIFO option when quotas are off.
    void add(Object[] e, Set<Long> wanted, boolean enabled) {
        DhGroundTile tile = (DhGroundTile) e[0];
        long k = tile.key();
        Integer rank = enabled ? ranks.get(k) : null;
        if (rank != null) {
            e[5] = rank.longValue();
            base.add(e);
        } else {
            e[5] = enabled ? (wanted.contains(k) ? 0L : 256L) + tile.tier : 0L;
            detail.add(e);
        }
    }

    int size() { return base.size() + detail.size(); }
    int baseWaiting() { return base.size(); }

    private boolean takeBase() {
        return !base.isEmpty() && (consecutive < 3 || detail.isEmpty());
    }

    Object[] peek() { return takeBase() ? base.peek() : detail.peek(); }

    void poll() {
        if (takeBase()) {
            consecutive = Math.min(3, consecutive + 1);
            base.remove();
        } else {
            consecutive = 0;
            detail.remove();
        }
    }
}
