package com.yourname.radaraddon.world;

import com.mojang.datafixers.util.Either;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.LoadedChunkScan;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.FullChunkStatus;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Which chunk holders of one ChunkMap are loaded (FULL) and block-ticking (PERF-1, spark w3zWH1LOrx 10-27).
 * <p>
 * Two loops walk every holder of the map each tick only to find the loaded ones: vanilla tickChunks (through c2me's
 * includeAccessibleChunks, the full-chunk future) and VS 2.3's ServerLevel postTick (the ticking future, new physics
 * terrain). Every ticket also keeps an unloaded halo of holders 11 levels wide, and with players, ships and AI the map held
 * tens of thousands of them: the two getNow loops took 7.7 % + 7.6 % of the server thread. Only holders with live futures
 * matter to those loops, so ChunkMap.getChunks hands those two callers just the indexed holders (mixin.perf).
 * <p>
 * Kept at the end of ChunkHolder.updateFutures, the only place besides the constructor (all sentinels) that assigns the
 * full / ticking / entity-ticking futures. It ends with oldTicketLevel = ticketLevel, so fullStatus(getTicketLevel()) there
 * says exactly whether each future is live or the unloaded sentinel. Holding more than needed is harmless (the callers
 * still test each future); missing one is not. So each answer of the first {@link #WARMUP}, then one in
 * {@link #CHECK_EVERY}, is checked against the whole map first: a live holder missing from the index logs once and hands
 * every caller back to vanilla for the session. Off switch: {@code -Dradaraddon.chunkIndex=false}. Top-level (chunk tick path).
 * <p>
 * PERF-2b (spark 11-03, chunksFor 4.96 % of the busy server thread): tickChunks' own getChunks call is marked by
 * mixin.perf.MixinServerChunkCacheScanMark (set just before the call, cleared just after), so it no longer walks the stack;
 * unmarked calls (VS postTick, anyone else, or the mark not woven) are still classified by {@link ChunkScanCaller}. The holder
 * list is handed out again while the index version, the visibleChunkMap instance and its size are unchanged
 * ({@link ChunkHolderList}); every self-checked answer also rebuilds it and compares, and a difference logs once and rebuilds
 * every call from then on. Off switch for the reuse alone: {@code -Dradaraddon.chunkIndexReuse=false}.
 */
public final class ChunkHolderIndex {
    static final int WARMUP = 64, CHECK_EVERY = 256;
    private static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("radaraddon.chunkIndex"));
    private static volatile boolean announced;
    private static volatile boolean reuse = !"false".equalsIgnoreCase(System.getProperty("radaraddon.chunkIndexReuse"));

    /** Packed arrays (PERF-2): walked twice a tick, so iteration must not scan a hash table. */
    private final DenseLongSet full = new DenseLongSet();
    private final DenseLongSet ticking = new DenseLongSet();
    /** Indexed positions absent from visibleChunkMap at the last check; forgotten if still absent at the next one. */
    private final LongOpenHashSet absent = new LongOpenHashSet();
    /** An updateFutures has reached this index (the ChunkHolder half of the mixin is in). */
    private boolean seen;
    private long answers;
    /** Invalidate on notes that can affect each list, including same-position holder replacement. */
    private long version, tickingVersion;
    private final ChunkHolderList fullList = new ChunkHolderList();
    private final ChunkHolderList tickingList = new ChunkHolderList();
    /** Diagnostics: holder lists built / handed out again. */
    long built, reused;

    public ChunkHolderIndex() {}

    public static boolean enabled() {
        return enabled;
    }

    static boolean reuseEnabled() {
        return reuse;
    }

    /** MixinServerChunkCacheScanMark: tickChunks is about to call map.getChunks() on this thread. */
    public static void markTickChunks(ChunkMap map) {
        ChunkScanCaller.mark(map);
    }

    /** MixinServerChunkCacheScanMark: that getChunks() call returned (or never reached our hook). */
    public static void unmarkTickChunks() {
        ChunkScanCaller.unmark();
    }

    /** ChunkHolder.updateFutures just ended for this holder. */
    public static void noteFutures(ChunkHolder holder, ChunkMap map) {
        if (!enabled || holder == null || !(map instanceof ChunkIndexHost host)) return;
        ChunkHolderIndex index = host.radaraddon$holderIndex();
        if (index == null) return;
        FullChunkStatus status = ChunkLevel.fullStatus(holder.getTicketLevel());
        index.note(holder.getPos().toLong(), status.isOrAfter(FullChunkStatus.FULL), status.isOrAfter(FullChunkStatus.BLOCK_TICKING));
    }

    /**
     * ChunkMap.getChunks for the two whole-map loops: the indexed holders (loaded for tickChunks, block-ticking for VS),
     * or null to let vanilla answer (any other caller, index off, or not trusted).
     */
    @Nullable
    public static Iterable<ChunkHolder> chunksFor(ChunkMap map) {
        boolean marked = ChunkScanCaller.take(map); // first: a mark never outlives the call it was set for
        if (!enabled || !(map instanceof ChunkIndexHost host)) return null;
        ChunkHolderIndex index = host.radaraddon$holderIndex();
        if (index == null) return null;
        int caller = marked ? ChunkScanCaller.TICK_CHUNKS : ChunkScanCaller.classify();
        if (caller == ChunkScanCaller.OTHER) return null;
        Long2ObjectMap<?> visible = LoadedChunkScan.visibleMap(map);
        if (visible == null) return null;
        synchronized (index) {
            if (!index.seen) return null;
            long n = index.answers++;
            boolean verify = n < WARMUP || n % CHECK_EVERY == 0;
            if (verify && !index.check(visible)) return null;
            return index.holders(visible, caller == ChunkScanCaller.VS_TERRAIN, verify);
        }
    }

    /** Holder lists {built, handed out again, stack walks} of this map's index (diagnostics, tests); null without an index. */
    @Nullable
    public static long[] reuseStats(ChunkMap map) {
        if (!(map instanceof ChunkIndexHost host)) return null;
        ChunkHolderIndex index = host.radaraddon$holderIndex();
        if (index == null) return null;
        synchronized (index) {
            return new long[]{index.built, index.reused, ChunkScanCaller.walks()};
        }
    }

    /** Positions of the loaded holders (a copy), once the index has passed its warm-up checks; else null. */
    @Nullable
    public static long[] loadedPositions(ChunkMap map) {
        if (!enabled || !(map instanceof ChunkIndexHost host)) return null;
        ChunkHolderIndex index = host.radaraddon$holderIndex();
        if (index == null) return null;
        synchronized (index) {
            if (!index.seen || index.answers < WARMUP) return null;
            return index.full.toLongArray();
        }
    }

    private synchronized void note(long pos, boolean isFull, boolean isTicking) {
        // Ticket churn outside both lists cannot change either snapshot. Never skip a live
        // note: a replacement holder can have exactly the same level and position.
        if (seen && !isFull && !isTicking && !full.contains(pos) && !ticking.contains(pos)) return;
        seen = true;
        version++;
        if (isFull) full.add(pos);
        else full.remove(pos);
        if (isTicking) {
            ticking.add(pos);
            tickingVersion++;
        } else if (ticking.remove(pos)) {
            tickingVersion++;
        }
    }

    /**
     * The indexed holders present in visible. Handed out again while nothing they were built from changed (PERF-2b); a
     * self-checked answer (verify) rebuilds and compares, element by element (holder identity, same order).
     */
    private Iterable<ChunkHolder> holders(Long2ObjectMap<?> visible, boolean tickingOnly, boolean verify) {
        ChunkHolderList cache = tickingOnly ? tickingList : fullList;
        long revision = tickingOnly ? tickingVersion : version;
        int size = visible.size();
        if (reuse && cache.matches(revision, visible, size)) {
            if (!verify) {
                reused++;
                return cache.list;
            }
            List<ChunkHolder> fresh = build(visible, tickingOnly);
            if (fresh.equals(cache.list)) {
                reused++;
                return cache.list;
            }
            reuse = false;
            fullList.clear();
            tickingList.clear();
            RadarAddonMod.LOGGER.warn("[ChunkIndex] reused holder list differs from a fresh one ({} vs {} holders); rebuilding every call from now on",
                    cache.list.size(), fresh.size());
            return fresh;
        }
        List<ChunkHolder> fresh = build(visible, tickingOnly);
        if (reuse) cache.set(revision, visible, size, fresh);
        return fresh;
    }

    private List<ChunkHolder> build(Long2ObjectMap<?> visible, boolean tickingOnly) {
        built++;
        DenseLongSet set = tickingOnly ? ticking : full;
        int n = set.size();
        ArrayList<ChunkHolder> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Object o = visible.get(set.get(i));
            if (o instanceof ChunkHolder h) out.add(h);
        }
        return Collections.unmodifiableList(out);
    }

    /** Every holder in the map with a live future is indexed (else off for the session); forgets positions gone twice running. */
    private boolean check(Long2ObjectMap<?> visible) {
        try {
            for (Object o : visible.values()) {
                if (!(o instanceof ChunkHolder h)) continue;
                boolean tick = live(h.getTickingChunkFuture()) || live(h.getEntityTickingChunkFuture());
                if (!tick && !live(h.getFullChunkFuture())) continue;
                long pos = h.getPos().toLong();
                if (!full.contains(pos) || (tick && !ticking.contains(pos))) {
                    enabled = false;
                    RadarAddonMod.LOGGER.warn("[ChunkIndex] live chunk {} (level {}, ticking {}) is not indexed; whole-map scans use vanilla from now on",
                            h.getPos(), h.getTicketLevel(), tick);
                    return false;
                }
            }
            LongIterator it = absent.iterator();
            while (it.hasNext()) {
                long pos = it.nextLong();
                if (visible.get(pos) != null) continue;
                full.remove(pos);
                if (ticking.remove(pos)) tickingVersion++;
                version++;
            }
            absent.clear();
            for (int i = 0, n = full.size(); i < n; i++) {
                long pos = full.get(i);
                if (visible.get(pos) == null) absent.add(pos);
            }
            if (!announced) {
                announced = true;
                RadarAddonMod.LOGGER.info("[ChunkIndex] on: {} of {} chunk holders loaded, {} ticking", full.size(), visible.size(), ticking.size());
            }
            return true;
        } catch (Throwable t) {
            enabled = false;
            RadarAddonMod.LOGGER.warn("[ChunkIndex] self-check failed; whole-map scans use vanilla from now on", t);
            return false;
        }
    }

    private static boolean live(CompletableFuture<? extends Either<?, ?>> future) {
        if (future == null) return false;
        Either<?, ?> done = future.getNow(null);
        return done != null && done.left().isPresent();
    }
}
