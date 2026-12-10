package com.yourname.radaraddon.dhground;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One world's observed layer. All public methods except close are called by the server tick owner.
 * A single detached job, finite request/cache/IO queues and the caller's GLOBAL deadline bound work.
 * Failed copies, over-complex chunks and absent disk data never replace a complete cached snapshot.
 */
public final class DhGroundObjectStore implements AutoCloseable {
    public static final int MAX_CACHE = 1024, MAX_REQUESTS = 128, MAX_COMPLETED = 128, MATERIALS_PER_TICK = 32;
    public static final int REFRESH_TICKS = 200, RETRY_TICKS = 40, REQUEST_TTL_TICKS = 100;
    public final long epoch;
    private final Consumer<String> warn;
    private final DhGroundObjectDisk disk;
    private final ExecutorService worker;
    private final LinkedHashMap<Long, DhGroundObjectEntry> entries = new LinkedHashMap<>(64, .75f, true);
    private final LinkedHashMap<Long, DhGroundObjectEntry> pending = new LinkedHashMap<>();
    private final LinkedHashMap<Long, DhGroundObjectChunk> complete = new LinkedHashMap<>();
    private final LinkedHashSet<Long> missing = new LinkedHashSet<>();
    private final LinkedHashMap<Long, DhGroundObjectEdit> edits = new LinkedHashMap<>();
    // Retain only revision proofs, not chunk arrays. A restored cache is provisional until real-world/DH source is checked.
    private final LinkedHashMap<Long, Long> verified = new LinkedHashMap<>(64, .75f, true);
    private Long priorityKey;
    private DhGroundObjectJob job;
    private long sequence, clock, warnedAt = Long.MIN_VALUE;
    private boolean closed;
    public long copyAttempts, copyRejected, buildRejected, lastCopyNanos, maxCopyNanos;

    public DhGroundObjectStore(Path dir, long stamp, long epoch, Consumer<String> warn) {
        this.epoch = epoch; this.warn = warn; this.disk = new DhGroundObjectDisk(dir, stamp, warn);
        this.worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "radaraddon-object-build"); t.setDaemon(true); return t;
        });
    }

    /** Does not read the world or the disk. The caller determines its player/camera interest range. */
    public void request(int cx, int cz, long tick) {
        if (closed) return;
        clock = tick;
        long key = DhGroundObjectChunk.key(cx, cz);
        DhGroundObjectEntry e = entries.get(key);
        if (e == null) {
            if (entries.size() >= MAX_CACHE && !evict()) return;
            e = new DhGroundObjectEntry(cx, cz); entries.put(key, e);
        }
        e.requested = tick;
        if (!e.diskKnown && !e.loading && disk.request(cx, cz, e.generation)) e.loading = true;
        if (tick >= e.retryAt && (e.captured == Long.MIN_VALUE || tick - e.captured >= REFRESH_TICKS)
                && (job == null || job.entry != e) && pending.size() < MAX_REQUESTS) pending.put(key, e);
    }

    /** Missing is emitted only after this cache's on-disk lookup has completed. */
    public List<Long> drainMissing(int max) {
        List<Long> out = new ArrayList<>();
        for (var it = missing.iterator(); it.hasNext() && out.size() < Math.max(0, Math.min(32, max));) {
            out.add(it.next()); it.remove();
        }
        return out;
    }
    private void needWorld(DhGroundObjectEntry e) {
        if (e.diskKnown && e.captured == Long.MIN_VALUE && missing.size() < MAX_REQUESTS) missing.add(e.key);
    }
    public boolean current(int cx, int cz) {
        DhGroundObjectEntry e = entries.get(DhGroundObjectChunk.key(cx, cz));
        return e != null && e.chunk != null && e.captured != Long.MIN_VALUE && !edits.containsKey(e.key);
    }
    /** Keeps the lease request alive without discarding a detached in-progress copy. */
    public void prepared(int cx, int cz, long tick) {
        request(cx, cz, tick);
        DhGroundObjectEntry e = entries.get(DhGroundObjectChunk.key(cx, cz));
        if (e != null && !current(cx, cz) && (job == null || job.entry != e)) {
            DhGroundObjectEdit edit = edits.get(e.key);
            e.retryAt = edit == null ? 0 : edit.readyAt;
            if (tick >= e.retryAt && pending.size() < MAX_REQUESTS) pending.put(e.key, e);
        }
    }
    public void changed(int cx, int cz, long tick) {
        request(cx, cz, tick); dirty(cx, cz); priorityKey = DhGroundObjectChunk.key(cx, cz);
        DhGroundObjectEntry e = entries.get(priorityKey);
        if (e != null) { DhGroundObjectEdit edit = new DhGroundObjectEdit(tick); edits.put(e.key, edit); e.retryAt = edit.readyAt; }
    }
    /** Owner-thread import; actual captures/edits and already complete local records always win. */
    public boolean importExisting(DhGroundObjectChunk chunk, long tick) {
        if (closed || chunk == null) return false;
        request(chunk.chunkX, chunk.chunkZ, tick);
        DhGroundObjectEntry e = entries.get(chunk.key());
        if (e == null || !e.diskKnown || e.loading || e.captured != Long.MIN_VALUE || e.generation != 0 || (job != null && job.entry == e)) return false;
        e.captured = tick; e.retryAt = tick + REFRESH_TICKS; e.diskKnown = true;
        pending.remove(e.key); missing.remove(e.key); install(e, chunk, true); validated(e); return true;
    }

    public DhGroundObjectChunk get(int cx, int cz) {
        DhGroundObjectEntry e = entries.get(DhGroundObjectChunk.key(cx, cz)); return e == null ? null : e.chunk;
    }

    /** Events improve latency; periodic recapture also catches edits made without Forge block events. */
    public void dirty(int cx, int cz) {
        DhGroundObjectEntry e = entries.get(DhGroundObjectChunk.key(cx, cz));
        if (closed || e == null) return;
        verified.remove(e.key); e.generation++; e.captured = Long.MIN_VALUE; e.retryAt = 0; e.diskKnown = true; e.requested = clock;
        if (pending.size() < MAX_REQUESTS) pending.put(e.key, e);
    }

    public List<DhGroundObjectChunk> drain(int max) {
        List<DhGroundObjectChunk> out = new ArrayList<>();
        for (var it = complete.entrySet().iterator(); it.hasNext() && out.size() < Math.min(MAX_COMPLETED, Math.max(0, max));) {
            out.add(it.next().getValue()); it.remove();
        }
        return out;
    }

    public boolean tick(ServerLevel level, long tick) { return tick(level, tick, System.nanoTime() + 500_000L); }

    /**
     * Returns true iff this call attempted the one same-tick section copy (even if its deadline expired).
     * The global owner must stop allowing copies after the first true result. No blocking Future.get or disk IO.
     */
    public boolean tick(ServerLevel level, long tick, long deadlineNanos) {
        if (closed || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || !level.getServer().isSameThread()) return false;
        clock = tick;
        for (DhGroundObjectDiskLoad loaded : disk.drain(4)) restored(loaded);
        flush(4);
        scheduleEdits(tick, deadlineNanos);
        if (job != null) advance(tick, deadlineNanos);
        if (job != null || System.nanoTime() >= deadlineNanos) return false;
        int skipped = 0;
        while (!pending.isEmpty() && skipped++ < 16 && System.nanoTime() < deadlineNanos) {
            DhGroundObjectEntry e = priorityKey == null ? null : pending.remove(priorityKey);
            priorityKey = null;
            if (e == null) { var it = pending.entrySet().iterator(); e = it.next().getValue(); it.remove(); }
            if (entries.get(e.key) != e || tick - e.requested > REQUEST_TTL_TICKS || tick < e.retryAt) continue;
            DhGroundObjectEdit edit = edits.get(e.key);
            if (edit != null && tick < edit.readyAt) continue;
            // A cheap non-loading check prevents a queue of disk-only, unloaded chunks consuming all copy attempts.
            if (level.getChunkSource().getChunkNow(e.x, e.z) == null
                    || com.yourname.radaraddon.vs2.VS2ReflectionHelper.isShipyardClaimChunk(level, e.x, e.z)) {
                needWorld(e); e.retryAt = tick + RETRY_TICKS; continue;
            }
            long start = System.nanoTime(); copyAttempts++;
            DhGroundObjectSnapshot snapshot;
            try { snapshot = DhGroundObjectCapture.copy(level, e.x, e.z, deadlineNanos); }
            catch (RuntimeException | LinkageError failure) { snapshot = null; warning("Observed copy rejected", failure, tick); }
            lastCopyNanos = System.nanoTime() - start; maxCopyNanos = Math.max(maxCopyNanos, lastCopyNanos);
            if (snapshot == null) { copyRejected++; e.retryAt = tick + RETRY_TICKS; return true; }
            DhGroundObjectJob next = new DhGroundObjectJob(e, snapshot); job = next;
            // The bound method captures only a detached snapshot, not this Store, Level or a live Chunk.
            next.paletteFuture = worker.submit(snapshot::palette);
            return true;
        }
        return false;
    }

    private void advance(long tick, long deadline) {
        DhGroundObjectJob active = job;
        if (entries.get(active.entry.key) != active.entry || active.entry.generation != active.generation) {
            active.cancel(); job = null; return;
        }
        try {
            if (active.palette == null) {
                if (!active.paletteFuture.isDone()) return;
                active.palette = active.paletteFuture.get();
            }
            for (int n = 0; active.nextMaterial < active.palette.size() && n < MATERIALS_PER_TICK && System.nanoTime() < deadline; n++) {
                BlockState state = active.palette.get(active.nextMaterial++);
                active.materials.put(state, DhGroundObjectCapture.material(active.snapshot, state));
            }
            if (active.nextMaterial < active.palette.size()) return;
            if (active.buildFuture == null) {
                DhGroundObjectSnapshot snapshot = active.snapshot;
                Map<BlockState, DhGroundObjectMaterial> materials = Collections.unmodifiableMap(new IdentityHashMap<>(active.materials));
                active.buildFuture = worker.submit(() -> DhGroundObjectCapture.build(snapshot, materials, 0));
                return;
            }
            if (!active.buildFuture.isDone()) return;
            DhGroundObjectChunk built = active.buildFuture.get();
            active.entry.captured = tick; active.entry.retryAt = tick + REFRESH_TICKS; active.entry.diskKnown = true;
            DhGroundObjectEdit edit = edits.get(active.entry.key);
            if (edit != null) {
                if (edit.confirming) edits.remove(active.entry.key);
                else { edit.confirming = true; edit.readyAt = Math.max(tick + 2, edit.confirmAt); active.entry.retryAt = edit.readyAt; }
            }
            install(active.entry, built, true); validated(active.entry); job = null;
        } catch (ExecutionException failure) {
            Throwable cause = failure.getCause() == null ? failure : failure.getCause();
            rejected(active, tick);
            if (cause instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
            warning("Observed chunk retained previous complete geometry", cause, tick);
        } catch (RuntimeException | LinkageError failure) {
            rejected(active, tick);
            warning("Observed chunk retained previous complete geometry", failure, tick);
        } catch (InterruptedException failure) { Thread.currentThread().interrupt(); active.cancel(); job = null; }
        catch (Error fatal) { active.cancel(); job = null; throw fatal; }
    }

    private void rejected(DhGroundObjectJob active, long tick) {
        buildRejected++; active.entry.retryAt = tick + REFRESH_TICKS; active.cancel(); job = null;
    }

    private void restored(DhGroundObjectDiskLoad loaded) {
        // Even a dirty-generation result establishes a revision floor. Its geometry remains ineligible for publishing.
        if (loaded.chunk() != null) sequence = Math.max(sequence, loaded.chunk().revision);
        DhGroundObjectEntry e = entries.get(loaded.key());
        if (e == null) return;
        e.loading = false;
        if (e.generation != loaded.generation()) return;
        e.diskKnown = true;
        if (e.chunk == null && loaded.chunk() != null) {
            install(e, loaded.chunk(), false);
            if (verified.getOrDefault(e.key, -1L) == e.chunk.revision) e.captured = clock;
        }
        needWorld(e);
    }

    private void install(DhGroundObjectEntry e, DhGroundObjectChunk next, boolean persist) {
        missing.remove(e.key);
        if (e.chunk != null && e.chunk.sameContent(next)) return;
        if (persist) {
            if (sequence == Long.MAX_VALUE) throw new IllegalStateException("Observed revision exhausted");
            e.chunk = next.withRevision(++sequence);
        } else {
            // Cache eviction/reload is not a world edit. Keeping the on-disk revision preserves Watch.sent de-duplication.
            sequence = Math.max(sequence, next.revision); e.chunk = next;
        }
        e.dirty = persist;
        if (complete.size() >= MAX_COMPLETED && !complete.containsKey(e.key)) {
            var it = complete.entrySet().iterator(); it.next(); it.remove();
        }
        complete.put(e.key, e.chunk);
        if (e.dirty && disk.put(e.chunk)) e.dirty = false;
    }

    private void scheduleEdits(long tick, long deadline) {
        int examined = 0;
        for (var it = edits.entrySet().iterator(); it.hasNext() && examined++ < MAX_REQUESTS && System.nanoTime() < deadline;) {
            var next = it.next(); DhGroundObjectEntry e = entries.get(next.getKey());
            if (e == null) { it.remove(); continue; }
            if (tick - e.requested > REQUEST_TTL_TICKS && (job == null || job.entry != e)) {
                e.captured = Long.MIN_VALUE; verified.remove(e.key); it.remove(); continue;
            }
            if (tick >= next.getValue().readyAt && (job == null || job.entry != e) && pending.size() < MAX_REQUESTS) pending.put(e.key, e);
        }
    }

    private void validated(DhGroundObjectEntry e) {
        if (edits.containsKey(e.key)) return;
        verified.put(e.key, e.chunk.revision);
        while (verified.size() > 8192) { var it = verified.entrySet().iterator(); it.next(); it.remove(); }
    }

    private boolean evict() {
        for (var it = entries.entrySet().iterator(); it.hasNext();) {
            DhGroundObjectEntry e = it.next().getValue();
            if (e.loading || pending.containsKey(e.key) || (job != null && job.entry == e)
                    || (edits.containsKey(e.key) && clock - e.requested <= REQUEST_TTL_TICKS)) continue;
            if (e.dirty && disk.isWriting() && !disk.put(e.chunk)) continue;
            missing.remove(e.key); edits.remove(e.key); it.remove(); return true;
        }
        return false;
    }

    private void flush(int max) {
        int count = 0;
        for (DhGroundObjectEntry e : entries.values()) if (e.dirty) {
            if (disk.put(e.chunk)) e.dirty = false;
            if (++count >= max) break;
        }
    }

    private void warning(String message, Throwable failure, long tick) {
        if (warn != null && (warnedAt == Long.MIN_VALUE || tick - warnedAt >= 200)) {
            warnedAt = tick;
            StringWriter stack = new StringWriter(); failure.printStackTrace(new PrintWriter(stack));
            warn.accept(message + "\n" + stack);
        }
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        if (job != null) { job.cancel(); job = null; }
        worker.shutdownNow(); flush(DhGroundObjectDisk.MAX_PENDING_WRITES); disk.close();
        entries.clear(); pending.clear(); complete.clear(); missing.clear(); edits.clear(); verified.clear(); priorityKey = null;
    }
}
