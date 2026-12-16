package com.yourname.radaraddon.client.perf;

/** Render thread only. Never feed GUI stalls into server scheduling. */
public final class RenderPacing {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableRenderPacing");
    private static long last, until;
    private static int slow;

    private static long entityUntil;
    private static int entityTier;
    private RenderPacing() {}

    public static void entities(long elapsed, long now) {
        if (OFF || elapsed < 8_000_000L) return;
        entityTier = Math.max(entityPressure(now), elapsed >= 16_000_000L ? 2 : 1);
        entityUntil = now + 90_000_000L;
    }

    public static int entityPressure(long now) {
        return now < entityUntil ? entityTier : 0;
    }

    public static void frame(long now, boolean reset) {
        long delta = now - last;
        if (reset || last == 0 || delta <= 0 || delta > 500_000_000L) {
            slow = 0;
            entityUntil = until = 0;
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
