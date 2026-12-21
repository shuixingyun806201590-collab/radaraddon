package com.yourname.radaraddon.client.perf;

import org.lwjgl.opengl.GL;

/** Bounded, non-blocking Xaero calibration. Never changes or schedules the actual uploads. */
public final class MapUploadTimer {
    static final int CAPACITY = 16;
    private static final MapUploadTimer[] LIVE = new MapUploadTimer[4];
    private final long[] accumulators, results;
    private final int[] totals, goals;
    private final boolean[] finished;
    private final int[] begin = new int[CAPACITY], end = new int[CAPACITY], types = new int[CAPACITY];
    private final long[] cpu = new long[CAPACITY];
    private final boolean[] pending = new boolean[CAPACITY];
    private MapUploadQueries queries;
    private Thread owner;
    private boolean failed, batch;
    private int current = -1;
    private long started;
    private long samples, skipped;

    MapUploadTimer(long[] accumulators, long[] results, int[] totals, int[] goals, boolean[] finished,
                   MapUploadQueries queries) {
        this.accumulators = accumulators; this.results = results; this.totals = totals;
        this.goals = goals; this.finished = finished; this.queries = queries;
    }

    // Object-only boundary: external Mixins must not link our implementation in their descriptors.
    public static Object create(long[] accumulators, long[] results, int[] totals, int[] goals, boolean[] finished) {
        int size = goals.length;
        if (size != 7 || accumulators.length != size || results.length != size || totals.length != size
                || finished.length != size) return null;
        for (int goal : goals) if (goal <= 0) return null;
        return new MapUploadTimer(accumulators, results, totals, goals, finished, null);
    }

    public static boolean ready(Object value) {
        if (!(value instanceof MapUploadTimer timer)) return false;
        try { return timer.prepare(); }
        catch (RuntimeException | LinkageError error) { timer.fail(error); return false; }
    }
    public static boolean pre(Object value) {
        if (!(value instanceof MapUploadTimer timer) || !timer.batch || timer.failed) return false;
        try { timer.start(); return true; }
        catch (RuntimeException | LinkageError error) { timer.fail(error); return false; }
    }
    public static boolean post(Object value, int type) {
        if (!(value instanceof MapUploadTimer timer) || !timer.batch || timer.failed) return false;
        try { timer.stop(type); return true; }
        catch (RuntimeException | LinkageError error) { timer.fail(error); return false; }
    }

    private static boolean supportsTimestampQueries() {
        var caps = GL.getCapabilities();
        return (caps.OpenGL33 || caps.GL_ARB_timer_query)
                && caps.glQueryCounter != 0 && caps.glGetQueryObjectui64v != 0;
    }

    private boolean prepare() {
        batch = false;
        if (failed) return false;
        if (owner != null && owner != Thread.currentThread()) return false;
        boolean complete = true;
        for (boolean done : finished) complete &= done;
        if (complete) { close(); return false; }
        if (owner == null) {
            // Vanilla GLFW can request a 3.2 context even on recent hardware.
            // ARB_timer_query exposes the same core timestamp entry points.
            if (queries == null && !supportsTimestampQueries()) {
                fail(new IllegalStateException("OpenGL 3.3 timestamps unavailable")); return false;
            }
            int free = -1;
            for (int i = 0; i < LIVE.length; i++) if (LIVE[i] == null) { free = i; break; }
            if (free < 0) return false;
            owner = Thread.currentThread(); LIVE[free] = this;
            if (queries == null) queries = new NativeMapUploadQueries();
            for (int i = 0; i < CAPACITY; i++) {
                begin[i] = queries.create(); end[i] = queries.create();
                if (begin[i] == 0 || end[i] == 0) throw new IllegalStateException("timestamp allocation failed");
            }
            System.out.println("[RadarAddon] asynchronous map upload calibration active (16 slots)");
        }
        // Only harvest before the upload loop, never between its two isFinished(type) checks.
        current = -1;
        harvest();
        batch = true;
        return true;
    }

    void start() {
        if (current >= 0) throw new IllegalStateException("unpaired map upload sample");
        for (int i = 0; i < CAPACITY; i++) if (!pending[i]) {
            current = i; queries.stamp(begin[i]); started = System.nanoTime(); return;
        }
        skipped++; // The upload still runs; keep original conservative budgets until real samples arrive.
    }
    void stop(int type) {
        if (type < 0 || type >= goals.length) throw new IllegalArgumentException("upload type");
        if (current < 0) return;
        int slot = current;
        cpu[slot] = Math.max(0, System.nanoTime() - started);
        queries.stamp(end[slot]); types[slot] = type; pending[slot] = true; current = -1;
    }
    void harvest() {
        for (int i = 0; i < CAPACITY; i++) {
            if (!pending[i] || !queries.available(end[i]) || !queries.available(begin[i])) continue;
            long elapsed = queries.result(end[i]) - queries.result(begin[i]);
            if (elapsed < 0 || elapsed > Long.MAX_VALUE - cpu[i]) throw new IllegalStateException("invalid GPU interval");
            int type = types[i]; pending[i] = false;
            if (finished[type]) continue;
            // CPU submission plus GPU interval is deliberately conservative (may overlap).
            // Xaero's existing per-type min/default caps still govern the upload budget.
            long cost = elapsed + cpu[i];
            accumulators[type] = Math.addExact(accumulators[type], cost);
            totals[type]++; samples++;
            if (totals[type] >= goals[type]) {
                results[type] = accumulators[type] / totals[type]; finished[type] = true;
            }
        }
    }
    private void fail(Throwable error) {
        if (!failed) System.err.println("[RadarAddon] map upload calibration fallback: " + error);
        failed = true; close();
    }
    void close() {
        batch = false; current = -1;
        if (owner != null && owner != Thread.currentThread()) return;
        for (int i = 0; i < CAPACITY; i++) {
            deleteQuery(begin[i]); deleteQuery(end[i]);
            begin[i] = end[i] = 0; pending[i] = false;
        }
        for (int i = 0; i < LIVE.length; i++) if (LIVE[i] == this) LIVE[i] = null;
        if (owner != null) System.out.println("[RadarAddon] map upload calibration released samples=" + samples + " deferred=" + skipped);
        owner = null;
    }
    private void deleteQuery(int query) {
        if (query == 0) return;
        try { queries.delete(query); }
        catch (RuntimeException | LinkageError error) {
            // A lost context cannot be repaired here. Stop retrying and preserve the original uploader.
            if (!failed) System.err.println("[RadarAddon] map timestamp release failed: " + error);
            failed = true;
        }
    }
    public static void releaseAll() {
        for (MapUploadTimer timer : LIVE) if (timer != null) timer.close();
    }
}
