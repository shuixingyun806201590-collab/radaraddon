package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * What the road builder changed in one zone: the first state each block had (prior) and what the road put there (placed),
 * same contract as CampaignScars (own file per zone under data/radaraddon_campaign_roads, gzip, written on world save).
 * Undo restores prior only where the block is still what the road placed: anything a player changed since stays theirs.
 */
final class CampaignRoadJournal {
    /** VERSION 2 (JRN-1): the states by name (CampaignStateNames); 1, their run-time numbers, still read. */
    private static final int MAGIC = 0x52445231, VERSION = 2, CAP = 24_000_000;
    final int zone;
    Long2IntOpenHashMap prior = new Long2IntOpenHashMap(), placed = new Long2IntOpenHashMap();
    boolean dirty, loaded;

    CampaignRoadJournal(int zone) {
        this.zone = zone;
        prior.defaultReturnValue(-1);
        placed.defaultReturnValue(-1);
    }

    /**
     * RD-3 rebuild: blocks the previous plan placed that the new plan has not written yet. The builder's writes take keys out
     * ({@link #note}); {@link #teardown} restores the rest where nothing is left to build. Not saved: a restart mid-rebuild leaves
     * the remaining old blocks in place (running the rebuild again picks them up).
     */
    final it.unimi.dsi.fastutil.longs.LongOpenHashSet stale = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    private long[] staleKeys;
    private int stalePos;

    void markStale() {
        stale.addAll(placed.keySet());
        staleKeys = null;
    }

    /** RD-3 round 11: marks only the placed blocks whose position passes {@code which} (a detour's re-planned edges). */
    void markStale(java.util.function.LongPredicate which) {
        for (var it = placed.keySet().iterator(); it.hasNext(); ) { long k = it.nextLong(); if (which.test(k)) stale.add(k); }
        staleKeys = null;
    }

    /**
     * Restores up to {@code budget} stale blocks (highest first) in loaded chunks where {@code busy} says no section of the new plan
     * is still waiting (so a road under rebuild does not open a hole the builder fills a moment later); returns blocks handled.
     */
    int teardown(ServerLevel l, int budget, java.util.function.LongPredicate busy) {
        if (stale.isEmpty()) return 0;
        if (staleKeys == null || stalePos >= staleKeys.length) { staleKeys = stale.toLongArray(); java.util.Arrays.sort(staleKeys); stalePos = 0; }
        int n = 0, looked = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (; stalePos < staleKeys.length && n < budget && looked < 4096; stalePos++, looked++) {
            long k = staleKeys[staleKeys.length - 1 - stalePos];
            if (!stale.contains(k)) continue;
            p.set(k);
            if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null || busy.test(net.minecraft.world.level.ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4))) continue;
            n++;
            stale.remove(k);
            BlockState mine = Block.stateById(placed.get(k)), want = Block.stateById(prior.get(k)), cur = l.getBlockState(p);
            placed.remove(k);
            prior.remove(k);
            dirty = true;
            if (CampaignVillages.owns(l, p) || mine == null || want == null || cur.getBlock() != mine.getBlock()) continue;   // somebody changed it since: theirs now
            if (l.setBlock(p, want, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS)) CampaignFarPreparation.changed(l, p.getX() >> 4, p.getZ() >> 4);
            wake(l, p, want);
        }
        return n;
    }

    /**
     * RD-3 round 7: a restored natural leaf re-counts its distance to a log (its trunk may stay cleared under the new road); without
     * the tick it keeps the old distance and hangs in the air for good.
     */
    private static void wake(ServerLevel l, BlockPos p, BlockState s) {
        if (s.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock && !s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT))
            l.scheduleTick(p.immutable(), s.getBlock(), 1);
    }

    /** The builder found {@code pos} already as the new plan wants it: it is current, not stale. */
    void keep(BlockPos pos) {
        if (!stale.isEmpty()) stale.remove(pos.asLong());
    }

    /** Before the builder writes {@code pos}. */
    void note(BlockPos pos, BlockState before, BlockState after) {
        long k = pos.asLong();
        stale.remove(k);
        prior.putIfAbsent(k, Block.getId(before));
        placed.put(k, Block.getId(after));
        dirty = true;
    }

    int size() { return placed.size(); }

    /** Sorted snapshot of the keys being undone (highest y first); rebuilt when exhausted, not every tick. */
    private long[] undoKeys;
    private int undoPos;

    /** Restores up to {@code budget} blocks (highest first so gravel does not drop into the hole); returns blocks handled. */
    int undo(ServerLevel l, int budget) {
        if (placed.isEmpty()) return 0;
        if (undoKeys == null || undoPos >= undoKeys.length) { undoKeys = placed.keySet().toLongArray(); java.util.Arrays.sort(undoKeys); undoPos = 0; }
        int n = 0, looked = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (; undoPos < undoKeys.length && n < budget && looked < 4096; undoPos++, looked++) {
            long k = undoKeys[undoKeys.length - 1 - undoPos];
            if (!placed.containsKey(k)) continue;
            p.set(k);
            if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) continue;   // waits for the chunk; never loads it
            n++;
            BlockState mine = Block.stateById(placed.get(k)), want = Block.stateById(prior.get(k)), cur = l.getBlockState(p);
            placed.remove(k);
            prior.remove(k);
            dirty = true;
            if (CampaignVillages.owns(l, p) || mine == null || want == null || cur.getBlock() != mine.getBlock()) continue;   // somebody changed it since: theirs now
            if (l.setBlock(p, want, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS)) CampaignFarPreparation.changed(l, p.getX() >> 4, p.getZ() >> 4);
            wake(l, p, want);
        }
        return n;
    }

    /**
     * RD-11: one block put back as it was before the road wrote it (as {@link #undo} does it), and forgotten. False when the journal
     * does not hold it, its chunk is not loaded (nothing changes), or someone changed it since (then it is theirs: only forgotten).
     */
    boolean restore(ServerLevel l, long k) {
        if (!placed.containsKey(k)) return false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        p.set(k);
        if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) return false;
        BlockState mine = Block.stateById(placed.get(k)), want = Block.stateById(prior.get(k)), cur = l.getBlockState(p);
        placed.remove(k);
        prior.remove(k);
        dirty = true;
        if (CampaignVillages.owns(l, p) || mine == null || want == null || cur.getBlock() != mine.getBlock()) return false;
        if (l.setBlock(p, want, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS)) CampaignFarPreparation.changed(l, p.getX() >> 4, p.getZ() >> 4);
        wake(l, p, want);
        return true;
    }

    /** Blocks still to restore that sit in unloaded chunks (undo waits on those). */
    int pendingUnloaded(ServerLevel l) {
        int n = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (long k : placed.keySet()) { p.set(k); if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) n++; }
        return n;
    }

    static Path dir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("radaraddon_campaign_roads");
    }

    Path file(MinecraftServer server) {
        return dir(server).resolve("zone-" + zone + ".bin");
    }

    void load(ServerLevel l) {
        if (loaded) return;
        read(file(l.getServer()), false);
    }

    // A private background snapshot is never adopted after a partial read or a flush timeout.
    void read(Path f, boolean strict) {
        loaded = true;
        // CAMP-PERF: a write of this file may still be under way (a world left and entered again at once)
        long start = System.nanoTime();
        if (!CampaignFileWriter.flush(f)) {
            if (strict) throw new IllegalStateException("pending journal write for zone " + zone);
            RadarAddonMod.LOGGER.warn("Campaign road journal of zone {}: still being written; reading what is there", zone);
        }
        if (strict && !Files.notExists(f) && !Files.isRegularFile(f))
            throw new IllegalStateException("unreadable journal for zone " + zone);
        if (!Files.isRegularFile(f)) return;
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(new GZIPInputStream(Files.newInputStream(f), 1 << 16), 1 << 16))) {
            int version;
            if (in.readInt() != MAGIC || (version = in.readInt()) < 1 || version > VERSION) throw new IOException("bad road journal header");
            int[] names = version >= 2 ? CampaignStateNames.read(in) : null;
            int n = in.readInt();
            if (n < 0 || n > CAP) throw new IOException("road journal size " + n);
            // Records arrive in the writer's hash-table iteration order, not random order.
            // Growing from tiny tables causes long probe chains at intermediate sizes.
            if (n > 16 && prior.isEmpty() && placed.isEmpty()) {
                prior = new Long2IntOpenHashMap(Math.min(n, 4_000_000));
                placed = new Long2IntOpenHashMap(Math.min(n, 4_000_000));
                prior.defaultReturnValue(-1);
                placed.defaultReturnValue(-1);
            }
            byte[] bytes = new byte[Math.min(n, 4096) * 16];
            java.nio.ByteBuffer records = java.nio.ByteBuffer.wrap(bytes); // big endian, as DataOutputStream
            for (int left = n; left > 0; ) {
                int count = Math.min(left, 4096);
                in.readFully(bytes, 0, count * 16);
                records.rewind();
                for (int i = 0; i < count; i++) {
                    long k = records.getLong();
                    int a = records.getInt(), b = records.getInt();
                    prior.put(k, names == null ? a : CampaignStateNames.at(names, a));
                    placed.put(k, names == null ? b : CampaignStateNames.at(names, b));
                }
                left -= count;
            }
            long ms = (System.nanoTime() - start) / 1_000_000L;
            if (n >= 10000 || ms >= 50)
                RadarAddonMod.LOGGER.info("[JournalLoad] zone={} entries={} elapsedMs={}", zone, n, ms);
            if (names == null) dirty = true;                       // JRN-1: an old file written anew by name at the next save
        } catch (IOException ex) {
            if (strict) throw new java.io.UncheckedIOException(ex);
            RadarAddonMod.LOGGER.warn("Campaign road journal of zone {} not read: {}", zone, ex.toString());
        }
    }

    /** CAMP-PERF: set from the writer's thread when a write of this journal failed; the next save writes it anew. */
    private final java.util.concurrent.atomic.AtomicBoolean writeFailed = new java.util.concurrent.atomic.AtomicBoolean();

    /**
     * CAMP-PERF (spark 11-23: 7 s in one save on the server thread, 2 M entries compressed): the server thread only copies the
     * entries out (three arrays, in the map's order); naming the states, compressing and writing happen on
     * {@link CampaignFileWriter}'s thread, to a side file moved over the old one when whole. The file is byte for byte what it was.
     */
    boolean persisted() { return !dirty && !CampaignFileWriter.busy() && !writeFailed.get(); }

    void save(MinecraftServer server) {
        if (writeFailed.getAndSet(false)) dirty = true;
        if (!dirty) return;
        dirty = false;
        java.util.function.Consumer<Throwable> failed = ex -> {
            writeFailed.set(true);
            RadarAddonMod.LOGGER.warn("Campaign road journal of zone {} not saved (tried again at the next save): {}", zone, ex.toString());
        };
        if (placed.isEmpty()) { CampaignFileWriter.delete(file(server), failed); return; }
        int n = placed.size(), i = 0;
        long[] keys = new long[n];
        int[] before = new int[n], after = new int[n];
        // Millions of entries per city. Copy primitive values immediately from the reusable cursor.
        var entries = placed.long2IntEntrySet().fastIterator();
        while (entries.hasNext()) {
            var e = entries.next();
            keys[i] = e.getLongKey();
            before[i] = prior.get(keys[i]);
            after[i++] = e.getIntValue();
        }
        CampaignFileWriter.write(file(server), raw -> write(raw, keys, before, after), failed);
    }

    /** The file's content from a snapshot (the writer's thread; touches nothing of the game but the registry's state names). */
    static void write(java.io.OutputStream raw, long[] keys, int[] before, int[] after) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(new GZIPOutputStream(raw, 1 << 16), 1 << 16))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            CampaignStateNames.Out names = new CampaignStateNames.Out();
            for (int i = 0; i < keys.length; i++) { names.index(before[i]); names.index(after[i]); }
            names.write(out);
            out.writeInt(keys.length);
            for (int i = 0; i < keys.length; i++) { out.writeLong(keys[i]); out.writeInt(names.index(before[i])); out.writeInt(names.index(after[i])); }
        }
    }
}
