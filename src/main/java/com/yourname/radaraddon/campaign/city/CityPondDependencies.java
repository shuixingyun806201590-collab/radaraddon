package com.yourname.radaraddon.campaign.city;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** A city inspection retains only chunks it actually encountered missing. A durable fill needs only its next chunk. */
public final class CityPondDependencies<W> {
    public static final int MAX_EXTRA_CHUNKS = 4, WAIT_TICKS = 200;
    private final CityPondDependencyAccess<W> access;
    private final UUID owner = UUID.randomUUID();
    private final Map<Long, Boolean> requested = new LinkedHashMap<>();
    private W world;
    private long taskChunk, tick, lastProgress;
    private boolean sequential, excessive, waiting;

    public CityPondDependencies(CityPondDependencyAccess<W> access) { this.access = java.util.Objects.requireNonNull(access); }

    /** Ordinary inspection borrows only missing neighbours. A durable fill owns its current chunk independently. */
    public void begin(W nextWorld, long nextTask, long now, boolean fill) {
        if (world != nextWorld || taskChunk != nextTask || sequential != fill) {
            release(); world = nextWorld; taskChunk = nextTask; sequential = fill; lastProgress = now;
        }
        tick = now;
        for (var entry : requested.entrySet()) {
            boolean ready = access.prepare(world, entry.getKey(), owner);
            if (ready && !entry.getValue()) lastProgress = now;
            entry.setValue(ready);
        }
    }

    /** Called only after the live loaded-block check failed; no neighborhood is guessed or preloaded. */
    public void missing(CityPondPos position) {
        if (world == null) return;
        if (sequential) { holdFill(position); return; }
        long key = chunk(position);
        if (!waiting) { waiting = true; lastProgress = tick; }
        if (key == taskChunk) return; // the caller renews its own construction chunk
        if (requested.containsKey(key)) return;
        if (requested.size() == MAX_EXTRA_CHUNKS) { excessive = true; return; }
        boolean ready = access.prepare(world, key, owner);
        requested.put(key, ready);
        if (ready) lastProgress = tick;
    }

    /**
     * A durable fill holds exactly the chunk of its next actual position, even when somebody else loaded it.
     * Retire the previous chunk BEFORE offering the next one: no city may hold its construction chunk while
     * waiting for another fill chunk. The caller releases its separate construction lease before entering this path.
     */
    public boolean holdFill(CityPondPos position) {
        if (world == null || !sequential) return false;
        long key = chunk(position);
        Boolean held = requested.get(key);
        if (held != null) return held;
        retireRequests();
        boolean ready = access.prepare(world, key, owner);
        requested.put(key, ready);
        if (ready) lastProgress = tick;
        return ready;
    }

    /** A fresh inspection may safely omit scenery; a durable fill must retain its complete intent instead. */
    public String refusal() {
        if (sequential) return null;
        if (excessive) return "remote pond exceeds four additional resident chunks";
        if (waiting && tick - lastProgress >= WAIT_TICKS) return "remote pond dependency made no progress for 200 ticks";
        return null;
    }

    /** Only an existing, renewed dependency can wake a postponed inspection early.
     * In particular an empty set is not evidence that a locally missing chunk is back. */
    public boolean ready() {
        return !excessive && !requested.isEmpty() && !requested.containsValue(Boolean.FALSE);
    }

    public int requestedCount() { return requested.size(); }

    public void release() {
        retireRequests(); world = null; waiting = false; excessive = false;
    }

    private void retireRequests() {
        if (world != null) for (long chunk : requested.keySet()) access.release(world, chunk, owner);
        requested.clear();
    }

    public static long chunk(CityPondPos p) { return ((p.x() >> 4) & 0xffffffffL) | ((long)(p.z() >> 4) << 32); }
}
