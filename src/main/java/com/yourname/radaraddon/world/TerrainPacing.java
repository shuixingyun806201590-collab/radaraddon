package com.yourname.radaraddon.world;

import java.util.UUID;

/**
 * Render thread owns the samples. Workers see only a short lease, and no client references.
 * A burst can reserve the next frame before the 1s GC sampler reacts. A lone GUI stall
 * or a full heap without terrain work is insufficient. No changes to thread pools.
 */
public final class TerrainPacing {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableTerrainPacing");
    private static long last, activeUntil, strongUntil, softUntil, meshNs, glNs;
    private static int arrivals, late;
    private static volatile long expires;
    private static volatile int level;
    private static volatile UUID host;

    private TerrainPacing() {}

    public static void arrival() { if (arrivals < 4096) arrivals++; }

    public static void mesh(long nanos) { meshNs += Math.max(0, nanos); }

    public static void upload(long nanos) { glNs += Math.max(0, nanos); }

    public static void frame(long now, boolean reset, UUID localHost, boolean highHeap) {
        long dt = now - last;
        if (reset || OFF || last == 0 || dt <= 0 || dt > 500_000_000L || !java.util.Objects.equals(localHost, host)) {
            level = late = 0;
            activeUntil = strongUntil = softUntil = expires = now;
            host = localHost;
        } else {
            boolean burst = arrivals >= 4;
            boolean costly = meshNs >= 3_000_000L || glNs >= 4_000_000L;
            if (burst || costly) activeUntil = now + 450_000_000L;
            late = Math.max(0, Math.min(6, late + (dt >= 32_000_000L ? 2 : -1)));
            if (activeUntil > now) {
                if (dt >= 50_000_000L || glNs >= 8_000_000L || (highHeap && late >= 2) || late >= 4) {
                    strongUntil = now + 450_000_000L;
                    softUntil = now + 1_050_000_000L;
                } else if (burst || costly || late >= 2) {
                    softUntil = Math.max(softUntil, now + 400_000_000L);
                }
            }
            level = now < strongUntil ? 2 : now < softUntil ? 1 : 0;
            expires = now + 550_000_000L;
        }
        last = reset ? 0 : now;
        arrivals = 0;
        meshNs = glNs = 0;
    }

    public static int recent(long now) { return now < expires ? level : 0; }

    public static int integrated(long now) { return host != null ? recent(now) : 0; }

    public static int localPlayer(UUID player, long now) {
        return player != null && player.equals(host) ? recent(now) : 0;
    }

    public static long dhQueueBudget() {
        int p = recent(System.nanoTime());
        return p == 2 ? 750_000L : p == 1 ? 1_750_000L : 4_000_000L;
    }

    public static int outerLimit(int normal, int p) {
        return p == 0 ? normal : Math.min(normal, p == 1 ? 12 : 6);
    }

    public static int restoreInterval(int original, int p) {
        return p == 0 ? original : Math.max(original, p == 1 ? 12 : 22);
    }
}
