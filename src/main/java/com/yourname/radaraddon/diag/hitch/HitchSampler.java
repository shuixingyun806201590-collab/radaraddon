package com.yourname.radaraddon.diag.hitch;

import java.util.List;

/**
 * Spark-style stack sampler for the hitch report: while running, a daemon thread takes the stack of the render thread and
 * the integrated server thread every {@link #INTERVAL_MS} ms into short rings. Nothing is aggregated here; a slow frame or
 * tick asks for the samples of its own time window. Off unless /hitch start.
 */
public final class HitchSampler {
    public static final int INTERVAL_MS = 5;
    /** Deepest frames kept per sample (from the top of the stack). */
    static final int MAX_DEPTH = 160;
    static final HitchRing RENDER = new HitchRing(), SERVER = new HitchRing();
    private static volatile boolean running;
    private static Thread worker;

    private HitchSampler() {}

    public static boolean running() { return running; }

    public static synchronized void start(Thread render) {
        RENDER.thread = render;
        RENDER.clear();
        SERVER.clear();
        if (running) return;
        running = true;
        worker = new Thread(HitchSampler::loop, "radaraddon-hitch-sampler");
        worker.setDaemon(true);
        worker.setPriority(Thread.MAX_PRIORITY);
        worker.start();
    }

    public static synchronized void stop() {
        running = false;
        if (worker != null) worker.interrupt();
        worker = null;
        SERVER.thread = null;
    }

    /** Called from the server thread's own tick (single player): that is the thread to sample. */
    public static void bindServer(Thread t) { if (running && SERVER.thread != t) SERVER.thread = t; }

    static List<StackTraceElement[]> render(long from, long to) { return RENDER.window(from, to); }
    static List<StackTraceElement[]> server(long from, long to) { return SERVER.window(from, to); }

    private static void loop() {
        while (running) {
            sample(RENDER);
            sample(SERVER);
            try {
                Thread.sleep(INTERVAL_MS);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static void sample(HitchRing ring) {
        Thread t = ring.thread;
        if (t == null || !t.isAlive()) return;
        StackTraceElement[] st = t.getStackTrace();
        if (st.length == 0) return;
        if (st.length > MAX_DEPTH) st = java.util.Arrays.copyOf(st, MAX_DEPTH);
        ring.add(System.nanoTime(), st);
    }
}
