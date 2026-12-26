package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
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
    // Position -> dense row. Keep a single index so the two state IDs are
    // always captured and deleted together, even when a worker is writing.
    private JournalIndex index = new JournalIndex(16);
    // Server-thread cursors survive state replacements and copy-on-write, but not moved rows.
    private long layoutVersion;
    private static final int SHIFT = 11, ROWS = 1 << SHIFT, MASK = ROWS - 1;
    // Each row: packed position followed by the prior and placed IDs.
    private long[][] pages = new long[4][];
    private final java.util.BitSet shared = new java.util.BitSet();
    final Column prior = new Column(true), placed = new Column(false);
    boolean dirty, loaded;

    CampaignRoadJournal(int zone) {
        this.zone = zone;
    }

    // Owned by the server, or by the detached loader before adoption. The
    // writer sees only frozen pages and never changes this ownership bitmap.
    private long[] writable(int row) {
        int p = row >>> SHIFT;
        if (p == pages.length) pages = java.util.Arrays.copyOf(pages, p * 2);
        if (pages[p] == null) pages[p] = new long[ROWS * 2];
        else if (shared.get(p)) {
            pages[p] = pages[p].clone();
            shared.clear(p);
        }
        return pages[p];
    }

    private long[][] snapshot(int count) {
        int n = (count + MASK) >>> SHIFT;
        long[][] frozen = java.util.Arrays.copyOf(pages, n);
        shared.set(0, n);
        return frozen;
    }

    private static long pair(int before, int after) {
        return ((long)before << 32) | (after & 0xffffffffL);
    }

    private long states(int row) {
        return pages[row >>> SHIFT][(row & MASK) * 2 + 1];
    }

    private long keyAt(int row) {
        return pages[row >>> SHIFT][(row & MASK) * 2];
    }

    /**
     * The dense pages already contain every key. Store one row number plus one per slot
     * (zero means empty), in bounded arrays. Preserve the old fastutil map's layout:
     * same hash, linear probing, grow/shrink thresholds, zero key first, descending scan.
     * No index is retained by asynchronous writers, which only read frozen pages.
     */
    private final class JournalIndex extends it.unimi.dsi.fastutil.longs.AbstractLongSet {
        private static final int SLOT_BITS = 13, SLOTS = 1 << SLOT_BITS, SLOT_MASK = SLOTS - 1;
        private static final float LOAD = .75f;
        private final int minimum;
        private int[][] table;
        private int capacity, limit, count, zero;

        JournalIndex(int expected) {
            minimum = it.unimi.dsi.fastutil.HashCommon.arraySize(expected, LOAD);
            allocate(minimum);
        }

        private void allocate(int n) {
            table = new int[Math.max(1, n >>> SLOT_BITS)][Math.min(n, SLOTS)];
            capacity = n;
            limit = it.unimi.dsi.fastutil.HashCommon.maxFill(n, LOAD);
        }

        private int code(int slot) { return table[slot >>> SLOT_BITS][slot & SLOT_MASK]; }
        private void set(int slot, int value) { table[slot >>> SLOT_BITS][slot & SLOT_MASK] = value; }
        private int home(long key) {
            return (int) it.unimi.dsi.fastutil.HashCommon.mix(key) & (capacity - 1);
        }

        // Nonnegative slot if present. Otherwise the complement of the insertion slot.
        int find(long key) {
            if (key == 0) return zero == 0 ? ~capacity : capacity;
            int slot = home(key);
            for (;;) {
                int value = code(slot);
                if (value == 0) return ~slot;
                if (keyAt(value - 1) == key) return slot;
                slot = (slot + 1) & (capacity - 1);
            }
        }

        @Override public int size() { return count; }
        @Override public boolean contains(long key) { return find(key) >= 0; }
        int row(int slot) { return (slot == capacity ? zero : code(slot)) - 1; }
        int get(long key) {
            int slot = find(key);
            return slot < 0 ? -1 : row(slot);
        }

        // Called after the dense row has been filled, so a resize can already read its key.
        void point(int slot, int row) {
            if (slot == capacity) zero = row + 1;
            else set(slot, row + 1);
        }

        void append(int slot) {
            point(slot, count);
            if (++count > limit) resize(it.unimi.dsi.fastutil.HashCommon.arraySize(count + 1, LOAD));
        }

        private void resize(int n) {
            int[][] old = table;
            allocate(n);
            for (int p = old.length - 1; p >= 0; p--) {
                int[] page = old[p];
                for (int i = page.length - 1; i >= 0; i--) {
                    int v = page[i];
                    if (v == 0) continue;
                    int slot = home(keyAt(v - 1));
                    while (code(slot) != 0) slot = (slot + 1) & (capacity - 1);
                    set(slot, v);
                }
            }
        }

        int drop(long key) {
            int slot = find(key);
            if (slot < 0) return -1;
            int removed = row(slot);
            if (slot == capacity) zero = 0;
            else closeGap(slot);
            if (--count < limit / 4 && capacity > minimum) resize(capacity >>> 1);
            return removed;
        }

        // Move an entry only when the gap is on its circular probe path.
        private void closeGap(int gap) {
            int mask = capacity - 1;
            for (int pos = (gap + 1) & mask; ; pos = (pos + 1) & mask) {
                int v = code(pos);
                if (v == 0) { set(gap, 0); return; }
                int start = home(keyAt(v - 1));
                if (((gap - start) & mask) < ((pos - start) & mask)) {
                    set(gap, v);
                    gap = pos;
                }
            }
        }

        @Override public Rows iterator() { return new Rows(); }

        private final class Rows implements it.unimi.dsi.fastutil.longs.LongIterator {
            private int remaining = count, pos = capacity;
            private boolean zeroPending = zero != 0;

            @Override public boolean hasNext() { return remaining > 0; }
            @Override public long nextLong() { return keyAt(nextRow()); }

            int nextRow() {
                if (!hasNext()) throw new java.util.NoSuchElementException();
                remaining--;
                if (zeroPending) { zeroPending = false; return zero - 1; }
                while (pos > 0) {
                    int v = code(--pos);
                    if (v != 0) return v - 1;
                }
                throw new java.util.ConcurrentModificationException();
            }
        }
    }

    // First write wins for prior during building. Loading a duplicate record
    // must still replace both IDs (the file reader historically did this).
    private void putRow(long key, int before, int after, boolean load) {
        int slot = index.find(key);
        if (slot < 0) {
            int next = index.size();
            long[] page = writable(next);
            int at = (next & MASK) * 2;
            page[at] = key;
            page[at + 1] = pair(before, after);
            index.append(~slot);
            layoutVersion++;
        } else {
            int row = index.row(slot);
            long old = states(row);
            long value = pair(load ? before : (int)(old >>> 32), after);
            if (value != old) writable(row)[(row & MASK) * 2 + 1] = value;
        }
    }

    private void removeRow(long key) {
        int row = index.drop(key);
        if (row < 0) return;
        layoutVersion++;
        int last = index.size();
        if (row != last) {
            long[] tail = pages[last >>> SHIFT];
            int src = (last & MASK) * 2, dst = (row & MASK) * 2;
            long[] page = writable(row);
            page[dst] = tail[src];
            page[dst + 1] = tail[src + 1];
            index.point(index.find(page[dst]), row);
        }
        if ((last & MASK) == 0) {
            pages[last >>> SHIFT] = null;
            shared.clear(last >>> SHIFT);
        }
    }

    /** Existing journal readers use key order from the hash index. Roof and
     * tram repairs also replace individual placed IDs through this view. */
    final class Column {
        private final boolean before;

        Column(boolean before) { this.before = before; }
        int size() { return index.size(); }
        boolean isEmpty() { return index.isEmpty(); }
        boolean containsKey(long key) { return index.contains(key); }
        int get(long key) {
            int row = index.get(key);
            return row < 0 ? -1 : value(row);
        }
        private int value(int row) {
            long both = states(row);
            return before ? (int)(both >>> 32) : (int)both;
        }
        void put(long key, int id) {
            if (before) putRow(key, id, placed.get(key), true);
            else putRow(key, -1, id, false);
            dirty = true;
        }
        it.unimi.dsi.fastutil.longs.LongSet keySet() {
            return it.unimi.dsi.fastutil.longs.LongSets.unmodifiable(index);
        }
        Entries long2IntEntrySet() { return new Entries(); }

        final class Entries implements Iterable<Cursor> {
            @Override public Cursor iterator() { return fastIterator(); }
            Cursor fastIterator() { return new Cursor(); }
        }

        // All callers consume the entry immediately. Keep the original fast
        // iterator's allocation behaviour even for very large cities.
        final class Cursor implements java.util.Iterator<Cursor> {
            private final JournalIndex.Rows rows = index.iterator();
            private final long originalLayout = layoutVersion;
            boolean valid() { return originalLayout == layoutVersion; }
            private int row;
            public boolean hasNext() { return rows.hasNext(); }
            public Cursor next() { row = rows.nextRow(); return this; }
            long getLongKey() { return keyAt(row); }
            int getIntValue() { return value(row); }
        }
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
            removeRow(k);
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
        putRow(k, Block.getId(before), Block.getId(after), false);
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
            removeRow(k);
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
        removeRow(k);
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
        read(f, strict, null);
    }

    void read(Path f, boolean strict, java.util.function.IntConsumer checkpoint) {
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
            if (checkpoint != null) checkpoint.accept(0);
            if (n > 16 && index.isEmpty()) index = new JournalIndex(Math.min(n, 4_000_000));
            byte[] bytes = new byte[Math.min(n, 4096) * 16];
            java.nio.ByteBuffer records = java.nio.ByteBuffer.wrap(bytes); // big endian, as DataOutputStream
            for (int left = n; left > 0; ) {
                int count = Math.min(left, 4096);
                in.readFully(bytes, 0, count * 16);
                records.rewind();
                for (int i = 0; i < count; i++) {
                    long k = records.getLong();
                    int a = records.getInt(), b = records.getInt();
                    putRow(k, names == null ? a : CampaignStateNames.at(names, a),
                            names == null ? b : CampaignStateNames.at(names, b), true);
                }
                left -= count;
                if (checkpoint != null) checkpoint.accept(count);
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

    /** A save captures references to immutable pages. Mutations copy only
     * touched 32 KiB pages. Different pending saves may safely share pages
     * even when the writer coalesces jobs or a previous write fails. */
    boolean persisted() { return !dirty && !CampaignFileWriter.busy() && !writeFailed.get(); }

    void save(MinecraftServer server) {
        if (writeFailed.getAndSet(false)) dirty = true;
        if (!dirty) return;
        int n = size();
        if (n > CAP) {
            RadarAddonMod.LOGGER.warn("Campaign road journal of zone {} exceeds the readable record limit ({}), keeping previous file", zone, n);
            return;
        }
        java.util.function.Consumer<Throwable> failed = ex -> {
            writeFailed.set(true);
            RadarAddonMod.LOGGER.warn("Campaign road journal of zone {} not saved (tried again at the next save): {}", zone, ex.toString());
        };
        if (n == 0) CampaignFileWriter.delete(file(server), failed);
        else {
            long[][] frozen = snapshot(n);
            CampaignFileWriter.write(file(server), raw -> write(raw, frozen, n), failed);
        }
        dirty = false;
    }

    /** Same V2 palette and record format. Physical order is now dense row
     * order; each file has its own palette, and entries are keyed by position. */
    private static void write(java.io.OutputStream raw, long[][] pages, int n) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(new GZIPOutputStream(raw, 1 << 16), 1 << 16))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            CampaignStateNames.Out names = new CampaignStateNames.Out();
            for (int row = 0; row < n; row++) {
                long both = pages[row >>> SHIFT][(row & MASK) * 2 + 1];
                names.index((int)(both >>> 32));
                names.index((int)both);
            }
            names.write(out);
            out.writeInt(n);
            for (int row = 0; row < n; row++) {
                long[] page = pages[row >>> SHIFT];
                int at = (row & MASK) * 2;
                long both = page[at + 1];
                out.writeLong(page[at]);
                out.writeInt(names.index((int)(both >>> 32)));
                out.writeInt(names.index((int)both));
            }
        }
    }
}
