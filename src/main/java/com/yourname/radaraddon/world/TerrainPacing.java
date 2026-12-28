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
    private static int arrivals, late, ships;
    private static long entityNs, beforeRenderNs, packetNs;
    private static volatile long packetUntil;
    private static volatile int packetTier;
    private static int packets, windowPackets, windowLate;
    private static long windowStart;
    private static volatile long streamUntil, burstUntil;

    // Many cheap decodes may never cross the per-frame time threshold.
    // Latch only while arrivals coincide with slow frames AND heap pressure.
    private static void streamWindow(long now, long dt, boolean highHeap) {
        // Several cheap chunk applies can allocate MiBs without reaching packetNs.
        // Limit only subsequent outer sends. Never hold a decoded packet or a buffer.
        if (!highHeap) burstUntil = 0;
        else if (packets >= 4 && host != null) burstUntil = now + 200_000_000L;
        windowPackets += packets;
        if (dt >= 32_000_000L) windowLate++;
        if (now - windowStart < 250_000_000L) return;
        if (highHeap && windowPackets >= 8 && windowLate >= 2)
            streamUntil = now + 1_250_000_000L;
        windowStart = now;
        windowPackets = windowLate = 0;
    }

    public static boolean streaming(long now) {
        return streamUntil != 0 && now < streamUntil && now < expires;
    }

    static boolean streaming(UUID player, long now) {
        return player != null && player.equals(host) && streaming(now);
    }

    static int aheadBudget(UUID player, long now, int requested) {
        return streaming(player, now) ? Math.min(requested, 1) : requested;
    }

    /** Client main thread, after vanilla finished a chunk. Only publish a short
     * lease. A Netty callback must never queue, reorder or drop terrain here. */
    public static void packet(long elapsed,long now) {
        if (OFF || elapsed<=0 || last==0 || now<=last || now-last>2_000_000_000L) return;
        packets++;
        packetNs+=elapsed;
        int demand=packetNs>=6_000_000L ? 2 : packetNs>=2_500_000L ? 1 : 0;
        if (demand==0) return;
        if (packetUntil>now && demand<packetTier) return;
        packetTier=demand;
        packetUntil=now+(demand==2 ? 300_000_000L : 160_000_000L);
    }

    /** Applies only to already paced outer-ring packets to the integrated host.
     * Backlog relief prevents repeated bursts from starving fast flight. */
    static int outerBatch(UUID player,long now,int requested,int backlog) {
        if (player==null || !player.equals(host)) return requested;
        if (burstUntil != 0 && now < burstUntil) {
            // Leave a progress lane even at high debt. Normal backlog relief resumes on expiry.
            return Math.min(requested, backlog >= 64 ? 3 : 2);
        }
        boolean stream = streaming(now);
        if (!stream && now>=packetUntil) return requested;
        int cap=stream || packetTier==2 ? 2 : 4;
        if (backlog>=64) cap=Math.max(cap,6);
        else if (backlog>=24) cap=Math.max(cap,4);
        return Math.min(requested,cap);
    }
    private static volatile long contentionUntil;
    private static volatile long expires;
    private static volatile int level;
    private static volatile UUID host;

    private TerrainPacing() {}

    public static void arrival() { if (arrivals < 4096) arrivals++; }

    public static void ship() { if (ships < 4096) ships++; }

    public static void entities(long nanos) { entityNs += Math.max(0, nanos); }

    // Only the render thread consults unfinished frame counters. Avoid summing
    // nested timings. The existing forced and minimum-progress lanes still run.
    public static int renderPressure(long now) {
        int saved = Math.max(recent(now), now<packetUntil ? packetTier : 0);
        long age = now - last;
        if (OFF || last == 0 || age < 0 || age > 500_000_000L) return saved;
        // ClientLevel.tickEntities normally ends just before RenderTick START.
        long entityCost = Math.max(beforeRenderNs, entityNs);
        if (age >= 28_000_000L || glNs >= 8_000_000L || meshNs >= 6_000_000L
                || ships >= 24 || entityCost >= 12_000_000L) return 2;
        if (age >= 18_000_000L || glNs >= 4_000_000L || meshNs >= 3_000_000L
                || ships >= 8 || entityCost >= 8_000_000L) return Math.max(1, saved);
        return saved;
    }

    // GC sampler already requires concurrent slow frames. Publish only for
    // this integrated host, never from a remote client's slow GPU.
    public static void contention(long now) {
        if (!OFF && host != null && last != 0) contentionUntil = now + 1_500_000_000L;
    }

    public static boolean contended(long now) {
        return host != null && contentionUntil != 0 && now < contentionUntil && now < expires;
    }

    public static void mesh(long nanos) { meshNs += Math.max(0, nanos); }

    public static void upload(long nanos) { glNs += Math.max(0, nanos); }

    public static void frame(long now, boolean reset, UUID localHost, boolean highHeap) {
        long dt = now - last;
        if (reset || OFF || last == 0 || dt <= 0 || dt > 500_000_000L || !java.util.Objects.equals(localHost, host)) {
            level = late = 0;
            beforeRenderNs = 0;
            contentionUntil = packetUntil = 0;
            packetTier = windowPackets = windowLate = 0;
            windowStart = now;
            streamUntil = burstUntil = 0;
            activeUntil = strongUntil = softUntil = expires = now;
            host = localHost;
        } else {
            streamWindow(now, dt, highHeap);
            beforeRenderNs = entityNs;
            boolean burst = arrivals >= 4 || ships >= 8;
            boolean costly = meshNs >= 3_000_000L || glNs >= 4_000_000L;
            if (burst || costly || (entityNs >= 8_000_000L && (ships > 0 || arrivals > 0))
                    || (contentionUntil != 0 && now < contentionUntil)) activeUntil = now + 450_000_000L;
            late = Math.max(0, Math.min(6, late + (dt >= 32_000_000L ? 2 : -1)));
            if (activeUntil > now) {
                if (dt >= 50_000_000L || glNs >= 8_000_000L || ships >= 24 || (highHeap && late >= 2) || late >= 4) {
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
        arrivals = ships = packets = 0;
        packetNs = entityNs = meshNs = glNs = 0;
    }

    public static int recent(long now) { return now < expires ? level : 0; }

    public static int integrated(long now) { return host != null ? recent(now) : 0; }

    public static int localPlayer(UUID player, long now) {
        return player != null && player.equals(host) ? recent(now) : 0;
    }

    public static long dhQueueBudget() {
        int p = renderPressure(System.nanoTime());
        return p == 2 ? 750_000L : p == 1 ? 1_750_000L : 4_000_000L;
    }

    public static int outerLimit(int normal, int p) {
        return p == 0 ? normal : Math.min(normal, p == 1 ? 12 : 6);
    }

    public static int restoreInterval(int original, int p) {
        return p == 0 ? original : Math.max(original, p == 1 ? 12 : 22);
    }
}
