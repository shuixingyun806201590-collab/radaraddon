package com.yourname.radaraddon.client.perf;

/** Only optional interpolation can yield. Keyframe advancement and uploads always run. */
public final class AtlasBudget {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableAtlasBudget");
    private static final long LIMIT = 850_000L;
    private static long start, spent;
    private static boolean active, saturated;
    private static int depth;

    private AtlasBudget() {}

    public static void frame(boolean playing) {
        active = playing;
        saturated = false;
        depth = 0;
        spent = 0;
    }

    public static void begin(long now) {
        if (active && depth++ == 0) start = now;
    }

    public static long end(long now) {
        if (!active || depth == 0 || --depth != 0) return 0;
        long elapsed = now - start;
        spent += elapsed;
        saturated = spent >= LIMIT;
        return elapsed;
    }

    public static boolean exhausted() {
        if (OFF || !active || depth == 0) return false;
        // Elapsed time cannot decrease inside one atlas cycle. Once the frame
        // budget is spent, avoid another clock read for every remaining sprite.
        if (!saturated) saturated = exhaustedAt(System.nanoTime());
        return saturated;
    }

    static boolean exhaustedAt(long now) {
        return active && depth > 0 && spent + (now - start) >= LIMIT;
    }
}
