package com.yourname.radaraddon.client.perf;

/** Render thread only. Never feed GUI stalls into server scheduling. */
public final class RenderPacing {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableRenderPacing");
    private static long last, until;
    private static int slow;

    private RenderPacing() {}

    public static void frame(long now, boolean reset) {
        long delta = now - last;
        if (reset || last == 0 || delta <= 0 || delta > 500_000_000L) {
            slow = 0;
            until = 0;
        } else if (delta >= 32_000_000L) {
            if (++slow >= 2) until = now + 400_000_000L;
        } else {
            slow = 0;
        }
        last = now;
    }

    public static boolean stressed() {
        return !OFF && until != 0 && until > last;
    }

    public static boolean yieldLight(int size, int done, long elapsed) {
        if (OFF || done >= size) return false;
        // Protect throughput on bursts. At severe backlog let vanilla catch up.
        if (size >= 512 || done < Math.max(2, (size + 19) / 20)) return false;
        return elapsed >= (stressed() ? 1_250_000L : 2_500_000L);
    }
}
