package com.yourname.radaraddon.dhground;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;

/**
 * A single server-wide bounded queue. FULL means data-ready, not block/entity ticking.
 * The backend creates a private future; cancelling this queue never cancels Minecraft's shared chunk future.
 */
public final class DhGroundObjectPrepareQueue<W> {
    public static final int MAX_PENDING = 256, MAX_ACTIVE = 4, MAX_READY = 4, MAX_HOLDERS = 4;
    public static final int HOLD_TICKS = 40, REQUEST_TICKS = 1200, COPY_TICKS = 200, RETRY_TICKS = 200;
    private final DhGroundObjectPrepareBackend<W> backend;
    private final int maxReady;
    private final LinkedHashMap<DhGroundObjectPrepareKey<W>, DhGroundObjectPrepareEntry<W>> pending = new LinkedHashMap<>();
    private final LinkedHashMap<DhGroundObjectPrepareKey<W>, DhGroundObjectPrepareEntry<W>> active = new LinkedHashMap<>();
    private final LinkedHashMap<DhGroundObjectPrepareKey<W>, Long> retry = new LinkedHashMap<>();
    private long ticketSequence;
    public long repriced, outside;

    /** Refresh waiting visual requests only. Positions are frozen for this tick.
     * No terrain lookups, ticket changes or edits to active/leased construction. */
    void refreshPriorities(long tick, java.util.function.ToDoubleFunction<DhGroundObjectPrepareKey<W>> score) {
        for (var it = pending.values().iterator(); it.hasNext();) {
            var e = it.next();
            if (e.actualWorld || !e.objectRequested || e.held(tick)) continue;
            double priority = score.applyAsDouble(e.key);
            if (!Double.isFinite(priority)) { it.remove(); outside++; }
            else { e.priority = priority; repriced++; }
        }
    }
    public long started, completed, cancelled, failed, timedOut, pressureTicks, deferred;

    public DhGroundObjectPrepareQueue(DhGroundObjectPrepareBackend<W> backend) { this(backend, MAX_READY); }
    /** A bounded construction footprint may need more ready chunks, never more concurrent generation. */
    public DhGroundObjectPrepareQueue(DhGroundObjectPrepareBackend<W> backend, int maxReady) {
        this.backend = backend; this.maxReady = Math.max(MAX_READY, Math.min(64, maxReady));
    }

    public boolean offer(W world, int x, int z, double priority, long tick, UUID owner) {
        if (world == null || !Double.isFinite(priority) || !backend.wanted(world, x, z)) return false;
        DhGroundObjectPrepareKey<W> key = new DhGroundObjectPrepareKey<>(world, x, z);
        if (retry.getOrDefault(key, Long.MIN_VALUE) > tick) return false;
        DhGroundObjectPrepareEntry<W> e = active.get(key);
        if (e == null) e = pending.get(key);
        if (e == null) {
            if (owner == null && backend.captured(world, x, z)) return false;
            if (pending.size() >= MAX_PENDING) {
                DhGroundObjectPrepareEntry<W> victim = null;
                for (DhGroundObjectPrepareEntry<W> v : pending.values())
                    if (!v.held(tick) && (victim == null || v.priority > victim.priority)) victim = v;
                if (victim == null || (owner == null && victim.priority <= priority)) return false;
                pending.remove(victim.key);
            }
            e = new DhGroundObjectPrepareEntry<>(key, tick, priority); pending.put(key, e);
        }
        e.requested = tick; e.priority = Math.min(e.priority, priority);
        if (owner == null) e.objectRequested = true;
        if (owner != null) {
            if (!e.holds.containsKey(owner) && e.holds.size() >= MAX_HOLDERS) return false;
            e.holds.put(owner, tick + HOLD_TICKS);
            if (active.containsKey(key) && !e.actualWorld) {
                // A city needs a real held FULL chunk; an in-flight DH-only read is insufficient.
                retire(e, true); active.remove(key); e.future = null; e.ready = e.unheldAt = Long.MIN_VALUE;
                pending.put(key, e);
            }
            e.actualWorld = true;
        }
        return true;
    }

    public void releaseOwner(W world, int x, int z, UUID owner) {
        if (owner == null) return;
        DhGroundObjectPrepareKey<W> key = new DhGroundObjectPrepareKey<>(world, x, z);
        DhGroundObjectPrepareEntry<W> e = active.get(key);
        if (e == null) e = pending.get(key);
        if (e != null) {
            e.holds.remove(owner);
            if (e.holds.isEmpty() && !e.objectRequested) {
                if (pending.remove(key) == null && e.ready == Long.MIN_VALUE && active.remove(key) != null) {
                    retire(e, true); cancelled++;
                }
            }
        }
    }

    // Only optional FULL starts. Share the even/quarter-rate phase so level 1
    // cannot miss the low-flight recovery slot (tick % 200 == 100).
    static boolean yieldNewTerrain(long tick, int memory, int pressure) {
        if (memory >= 2) return true;
        return pressure >= 2 ? (tick & 3) != 0 : (memory == 1 || pressure == 1) && (tick & 1) != 0;
    }

    /** Cleanup always runs, including under load and after the final watcher has disconnected. */
    public void tick(long tick, int concurrency, double maxMspt) {
        tick(tick, concurrency, maxMspt, 1);
    }

    /** Only the construction scheduler opts into a bounded multi-start batch. */
    public void tick(long tick, int concurrency, double maxMspt, int starts) {
        tick(tick, concurrency, maxMspt, starts, false);
    }

    /** The integrated client can temporarily yield new unheld terrain requests.
     * Completed work, releases and real construction leases must run every tick. */
    void tick(long tick, int concurrency, double maxMspt, int starts, boolean yieldVisual) {
        for (Iterator<DhGroundObjectPrepareEntry<W>> it = active.values().iterator(); it.hasNext();) {
            DhGroundObjectPrepareEntry<W> e = it.next();
            boolean held = e.held(tick);
            if (held) e.unheldAt = Long.MIN_VALUE;
            else if (e.ready != Long.MIN_VALUE && e.unheldAt == Long.MIN_VALUE) e.unheldAt = tick;
            if (!backend.wanted(e.key.world(), e.key.x(), e.key.z())
                    || (!held && !e.objectRequested && e.ready == Long.MIN_VALUE)) {
                retire(e, true); it.remove(); cancelled++; continue;
            }
            // A long-running city may finish an edit just before releasing its renewed FULL lease.
            // Start its finite capture/light-confirmation grace only when the last holder leaves.
            if ((e.ready == Long.MIN_VALUE && tick - e.started > REQUEST_TICKS)
                    || (e.ready != Long.MIN_VALUE && !held && tick - e.unheldAt > COPY_TICKS)) {
                retire(e, true); it.remove(); cooldown(e.key, tick); timedOut++; continue;
            }
            if (e.ready == Long.MIN_VALUE && e.future.isDone()) {
                try {
                    if (!Boolean.TRUE.equals(e.future.getNow(false))) {
                        if (backend.deferred(e.ticket)) {
                            // Pressure may have changed during disk/DH lookup. Keep
                            // at most one retry, without tying up a physical slot.
                            retire(e, false);
                            it.remove();
                            deferred++;
                            if (!e.retried && pending.size() < MAX_PENDING) {
                                e.future = null;
                                e.retried = true;
                                e.resumeAt = tick + 5;
                                pending.put(e.key, e);
                            } else cooldown(e.key, tick);
                            continue;
                        }
                        throw new IllegalStateException("Chunk preparation unavailable");
                    }
                    e.ready = tick;
                } catch (RuntimeException failure) {
                    retire(e, false); it.remove(); cooldown(e.key, tick); failed++;
                    backend.failure(e.key.world(), e.key.x(), e.key.z(), unwrap(failure)); continue;
                }
            }
            if (e.ready != Long.MIN_VALUE) {
                // Keep the capture request fresh without restarting an already-detached capture job.
                backend.ready(e.key.world(), e.key.x(), e.key.z(), tick);
                if (!held && backend.captured(e.key.world(), e.key.x(), e.key.z())) {
                    if (!e.actualWorld && e.objectRequested)
                        backend.completed(e.key.world(), e.started - e.enqueued, e.ready - e.started, tick - e.ready);
                    retire(e, false); it.remove(); completed++;
                }
            }
        }
        int limit = Math.max(0, Math.min(MAX_ACTIVE, concurrency));
        if (limit == 0) { clear(); return; }
        int remaining = Math.min(limit, Math.max(1, starts));
        for (int skipped = 0; inFlightCount() < limit && active.size() < limit + maxReady && !pending.isEmpty() && skipped < 16; skipped++) {
            DhGroundObjectPrepareEntry<W> next = null;
            double best = Double.POSITIVE_INFINITY;
            for (DhGroundObjectPrepareEntry<W> e : pending.values()) {
                if (tick < e.resumeAt) continue;
                boolean held = e.held(tick);
                if (yieldVisual && !held) continue;
                double score = held ? -1.0e15 : e.priority;
                if (next == null || score < best) { next = e; best = score; }
            }
            if (next == null) return;
            boolean held = next.held(tick);
            if ((!held && !next.objectRequested) || !backend.wanted(next.key.world(), next.key.x(), next.key.z())
                    || tick - next.requested > REQUEST_TICKS
                    || (!held && backend.captured(next.key.world(), next.key.x(), next.key.z()))) {
                pending.remove(next.key); continue;
            }
            double mspt = backend.millisPerTick(next.key.world());
            if (!Double.isFinite(mspt) || mspt > maxMspt) { pressureTicks++; return; }
            pending.remove(next.key);
            next.ticket = ++ticketSequence; next.started = tick;
            try {
                next.future = backend.acquire(next.key.world(), next.key.x(), next.key.z(), next.ticket, next.actualWorld);
                if (next.future == null) throw new IllegalStateException("No asynchronous chunk future");
                active.put(next.key, next); started++;
            } catch (RuntimeException | LinkageError failure) {
                // acquire may fail after adding its ticket; release is deliberately idempotent.
                retire(next, true); cooldown(next.key, tick); failed++;
                backend.failure(next.key.world(), next.key.x(), next.key.z(), unwrap(failure));
            } catch (Error fatal) { retire(next, true); throw fatal; }
            if (--remaining == 0) return;
        }
    }

    private static Throwable unwrap(Throwable failure) {
        return failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
    }
    private void cooldown(DhGroundObjectPrepareKey<W> key, long tick) {
        retry.remove(key); retry.put(key, tick + RETRY_TICKS);
        while (retry.size() > MAX_PENDING) { var it = retry.entrySet().iterator(); it.next(); it.remove(); }
    }
    private void retire(DhGroundObjectPrepareEntry<W> e, boolean cancel) {
        if (cancel && e.future != null) e.future.cancel(false);
        backend.release(e.key.world(), e.key.x(), e.key.z(), e.ticket);
    }
    public void closeWorld(W world) {
        pending.keySet().removeIf(k -> k.world() == world);
        retry.keySet().removeIf(k -> k.world() == world);
        for (Iterator<Map.Entry<DhGroundObjectPrepareKey<W>, DhGroundObjectPrepareEntry<W>>> it = active.entrySet().iterator(); it.hasNext();) {
            DhGroundObjectPrepareEntry<W> e = it.next().getValue();
            if (e.key.world() == world) { retire(e, true); it.remove(); cancelled++; }
        }
    }
    public void clear() {
        for (DhGroundObjectPrepareEntry<W> e : active.values()) { retire(e, true); cancelled++; }
        active.clear(); pending.clear(); retry.clear();
    }
    /** Construction only: consume an already successful private future on the server
     * thread before END housekeeping. Never block, and leave errors to normal cleanup. */
    public boolean promoteHeld(W world, int x, int z, UUID owner, long tick) {
        DhGroundObjectPrepareEntry<W> e = active.get(new DhGroundObjectPrepareKey<>(world, x, z));
        if (e == null || !e.actualWorld || e.holds.getOrDefault(owner, Long.MIN_VALUE) < tick) return false;
        if (e.ready != Long.MIN_VALUE) return true;
        if (tick - e.started > REQUEST_TICKS || !e.future.isDone() || e.future.isCompletedExceptionally()
                || !Boolean.TRUE.equals(e.future.getNow(false))) return false;
        e.ready = tick;
        return true;
    }

    public boolean holdsReady(W world, int x, int z, UUID owner, long tick) {
        DhGroundObjectPrepareEntry<W> e = active.get(new DhGroundObjectPrepareKey<>(world, x, z));
        return e != null && e.actualWorld && e.ready != Long.MIN_VALUE && e.holds.getOrDefault(owner, Long.MIN_VALUE) >= tick;
    }
    /** Finished FULL chunks may retain a short city/capture lease without consuming a worldgen concurrency slot. */
    public int inFlightCount() {
        int count = 0;
        for (DhGroundObjectPrepareEntry<W> e : active.values()) if (e.ready == Long.MIN_VALUE) count++;
        return count;
    }
    public int activeCount() { return active.size(); }
    public int pendingCount() { return pending.size(); }
}
