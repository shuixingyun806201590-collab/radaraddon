package com.yourname.radaraddon.destruction;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.Comparator;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongPredicate;
import java.util.function.Predicate;

/**
 * One wakeup per chunk, one detached asynchronous sort in flight. Only the server thread owns
 * chunks and rows, including during save. No polling individual expired cells in unloaded chunks.
 */
final class TerrainRestoreQueue {
    static final long DELAY = 6 * 60 * 60_000L;
    static final long RETRY = 30_000L;
    static final int MAX_CELLS = 524_288, MAX_CHUNKS = 16_384, MAX_PER_CHUNK = 16_384;
    private static final int VISITS = 12;
    private final Long2ObjectOpenHashMap<TerrainRestoreBatch> chunks = new Long2ObjectOpenHashMap<>();
    private final TreeSet<TerrainRestoreBatch> waiting = new TreeSet<>(
            Comparator.comparingLong((TerrainRestoreBatch b) -> b.checkAt).thenComparingLong(b -> b.chunk));
    private int size;
    private TerrainRestoreBatch active;
    private CompletableFuture<TerrainRestoreCell[]> sorting;
    private TerrainRestoreCell[] ordered;
    private int cursor;
    private long cutoff;

    int size() { return size; }
    boolean pending() { return size != 0 || active != null; }
    Iterable<TerrainRestoreBatch> batches() { return chunks.values(); }
    boolean contains(long chunk, long pos) {
        var batch = chunks.get(chunk);
        return batch != null && batch.rows.containsKey(pos);
    }

    boolean record(long chunk, long pos, int y, int state, int phase, long now) {
        if (size >= MAX_CELLS || now <= 0 || now >= Long.MAX_VALUE - DELAY) return false;
        TerrainRestoreBatch batch = chunks.get(chunk);
        if (batch == null) {
            if (chunks.size() >= MAX_CHUNKS) return false;
            chunks.put(chunk, batch = new TerrainRestoreBatch(chunk));
        }
        if (batch.rows.size() >= MAX_PER_CHUNK || batch.rows.containsKey(pos)) return false;
        var cell = new TerrainRestoreCell(pos, y, state, phase, now);
        batch.rows.put(pos, cell);
        size++;
        if (cell.due() < batch.checkAt) {
            if (batch != active) waiting.remove(batch);
            batch.checkAt = cell.due();
            if (batch != active) waiting.add(batch);
        }
        return true;
    }

    boolean cancel(long chunk, long pos) {
        var batch = chunks.get(chunk);
        if (batch == null || batch.rows.remove(pos) == null) return false;
        size--;
        if (batch != active && batch.rows.isEmpty()) {
            waiting.remove(batch);
            chunks.remove(chunk);
        }
        return true;
    }

    /** Compare only immutable scalar data. Expired terrain is bottom-up, then liquids, plants and safe block entities. */
    static TerrainRestoreCell[] order(TerrainRestoreCell[] rows, long asOf) {
        Arrays.sort(rows, Comparator.comparingLong((TerrainRestoreCell c) -> c.due() <= asOf ? 0L : c.due())
                .thenComparingInt(TerrainRestoreCell::phase).thenComparingInt(TerrainRestoreCell::y)
                .thenComparingLong(TerrainRestoreCell::position));
        return rows;
    }

    /** Only read or mutate the world through the two caller-thread callbacks. False from consume means retry. */
    int tick(long now, int budget, long deadline, LongPredicate ready, Predicate<TerrainRestoreCell> consume) {
        if (active != null && active.rows.isEmpty()) finish(Long.MAX_VALUE);
        if (budget <= 0) return 0;
        int checked = 0;
        for (int visit = 0; visit < VISITS && checked < budget && System.nanoTime() < deadline; visit++) {
            if (active == null) {
                if (waiting.isEmpty() || waiting.first().checkAt > now) break;
                var next = waiting.pollFirst();
                if (!ready.test(next.chunk)) {
                    next.checkAt = now + RETRY;
                    waiting.add(next);
                    continue;
                }
                active = next;
                active.checkAt = Long.MAX_VALUE;
                cutoff = now;
                var rows = active.rows.values().toArray(new TerrainRestoreCell[active.rows.size()]);
                sorting = CompletableFuture.supplyAsync(() -> order(rows, now));
                break;
            }
            if (ordered == null) {
                ordered = sorting.getNow(null);
                if (ordered == null) break;
            }
            if (now < cutoff || !ready.test(active.chunk)) {
                finish(now + RETRY);
                continue;
            }
            while (cursor < ordered.length && checked < budget && System.nanoTime() < deadline) {
                var cell = ordered[cursor++];
                checked++;
                if (active.rows.get(cell.position()) != cell) continue; // cancelled or broken again during sort
                if (cell.due() > cutoff) {
                    finish(cell.due()); // unexpired suffix is sorted by time
                    break;
                }
                if (consume.test(cell)) {
                    if (active.rows.get(cell.position()) == cell) cancel(active.chunk, cell.position());
                } else active.checkAt = Math.min(active.checkAt, now + RETRY);
            }
            if (active != null && cursor == ordered.length) finish(Long.MAX_VALUE);
        }
        return checked;
    }

    private void finish(long next) {
        if (active.rows.isEmpty()) chunks.remove(active.chunk);
        else {
            active.checkAt = Math.min(active.checkAt, next);
            waiting.add(active);
        }
        active = null;
        sorting = null;
        ordered = null;
        cursor = 0;
    }
}
