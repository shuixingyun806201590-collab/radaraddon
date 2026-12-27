package haihou.frame.continuity;

/** Only observes progress. GPU ownership and teardown stay on the producer and SR workers. */
final class NativeFrameWatch {
    static final NativeFrameWatch NGX = new NativeFrameWatch();
    private static final System.Logger LOG = System.getLogger("HaihouFrame");
    private static final long WARN = 3_000_000_000L, TRIP = 5_000_000_000L;
    private volatile Thread producer, worker, presenter;
    private volatile long render, dispatch, presented;
    private volatile boolean blocked;
    private volatile int frame;
    private boolean started; // render thread
    private long suspect;    // monitor thread
    private boolean reported;

    void capture(long now, int id, int width, int height) {
        if (render == 0) {
            producer = Thread.currentThread();
            if (!started) {
                Thread monitor = new Thread(this::observe, "Haihou FG progress");
                monitor.setDaemon(true);
                monitor.start();
                started = true;
            }
            LOG.log(System.Logger.Level.INFO, "[Frame108] NGX arm frame=" + id + " native=" + width + "x" + height);
        }
        beat(now, id);
    }

    void beat(long now, int id) { frame = id; render = now; }
    void idle() { render = 0; }
    boolean blocked() { return blocked; }

    void begin(long now) {
        if (worker != Thread.currentThread()) worker = Thread.currentThread();
        dispatch = now;
    }
    void end() { dispatch = 0; }
    void presented(long now) {
        if (render == 0) return;
        if (presenter != Thread.currentThread()) presenter = Thread.currentThread();
        presented = now;
    }

    // Require observation across polls, so one delayed wake after GC cannot latch
    // the run. A completed dispatch and a cut each invalidate their own sample.
    int poll(long now) {
        if (blocked) return 0;
        long d = dispatch, r = render;
        long t = d != 0 && now - d >= WARN ? d : r;
        if (t == 0 || now - t < WARN) {
            suspect = 0;
            reported = false;
            return 0;
        }
        if (suspect != t) {
            suspect = t;
            reported = false;
            return 0;
        }
        if (t != dispatch && t != render) return 0;
        if (now - t >= TRIP) {
            blocked = true;
            return 2;
        }
        if (reported) return 0;
        reported = true;
        return 1;
    }

    private static long age(long now, long stamp) {
        return stamp == 0 ? -1 : Math.max(0, (now - stamp) / 1_000_000L);
    }

    private static void trace(StringBuilder out, String role, Thread thread) {
        if (thread == null) return;
        out.append("\n  ").append(role).append(" ").append(thread.getName()).append(" ").append(thread.getState());
        StackTraceElement[] stack = thread.getStackTrace();
        for (int i = 0; i < Math.min(16, stack.length); i++) out.append("\n    ").append(stack[i]);
    }

    private void observe() {
        while (!blocked) {
            try { Thread.sleep(500); }
            catch (InterruptedException interrupted) { return; }
            long now = System.nanoTime();
            int result = poll(now);
            if (result == 0) continue;
            StringBuilder msg = new StringBuilder("[Frame108] ");
            msg.append(result == 2 ? "NGX suspended until restart" : "progress timeout")
                    .append(" frame=").append(frame).append(" renderAgeMs=").append(age(now,render))
                    .append(" dispatchAgeMs=").append(age(now,dispatch)).append(" realPresentAgeMs=").append(age(now,presented));
            trace(msg, "render", producer);
            trace(msg, "generation", worker);
            trace(msg, "present", presenter);
            LOG.log(System.Logger.Level.WARNING, msg.toString());
        }
    }
}
