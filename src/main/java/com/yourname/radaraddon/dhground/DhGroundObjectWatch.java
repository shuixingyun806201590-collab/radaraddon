package com.yourname.radaraddon.dhground;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;

/** All state belongs to the server thread; bounded even when the client never consumes its rendered objects. */
final class DhGroundObjectWatch {
    static final int MAX_SENT = 8192, MAX_PENDING = 128, MAX_PENDING_BYTES = 4 * 1024 * 1024;
    final ServerPlayer player;
    final DhGroundObjectWorld world;
    final DhGroundObjectScan near = new DhGroundObjectScan(), far = new DhGroundObjectScan();
    // More than the maximum 65x65 near scan; unchanged observations refresh access order too.
    final LinkedHashMap<Long, Long> sent = new LinkedHashMap<>(64, .75f, true);
    final LinkedHashMap<Long, DhGroundObjectChunk> pending = new LinkedHashMap<>();
    long subscription, expires, lastDemand, positionAt = Long.MIN_VALUE;
    int radius, anchorX, anchorZ, turns, pendingBytes, sentThisTick;
    double x, z;
    boolean positioned;
    private final DhGroundObjectFlightScan forward = new DhGroundObjectFlightScan();
    private boolean renewPending;
    private int livePass, viewChunks, leadPass;
    private int serviceTicks;
    private long pendingSubscription;
    private int pendingRadius;

    DhGroundObjectWatch(ServerPlayer player, DhGroundObjectWorld world, int radius, long subscription, long tick) {
        this.player = player; this.world = world; renew(radius, subscription, tick);
    }
    void renew(int radius, long subscription, long tick) {
        if (this.subscription != subscription || this.radius != radius) {
            sent.clear(); pending.clear(); pendingBytes = 0; positioned = false;
        }
        this.subscription = subscription; this.radius = radius; expires = tick + 120; lastDemand = tick; renewPending = false;
    }
    /** Coalesce rapid changes instead of dropping the only request for the client's current token. */
    void requestRenew(int radius, long subscription, long tick) {
        expires = tick + 120;
        if (tick - lastDemand >= 10) renew(radius, subscription, tick);
        else { pendingRadius = radius; pendingSubscription = subscription; renewPending = true; }
    }
    void applyQueuedRenew(long tick) {
        if (renewPending && tick - lastDemand >= 10) renew(pendingRadius, pendingSubscription, tick);
    }
    void position(double x, double z, int nearRadius) {
        forward.position(x, z, positioned);
        if (!positioned || !forward.moving()) livePass = leadPass = 0;
        if (world != null) timing(world.timing);
        viewChunks = Math.max(2, nearRadius - 2);
        this.x = x; this.z = z;
        int cx = (int) Math.floor(x / 16), cz = (int) Math.floor(z / 16);
        if (!positioned || Math.abs((long) cx - anchorX) >= 8 || Math.abs((long) cz - anchorZ) >= 8) {
            anchorX = cx; anchorZ = cz; positioned = true;
            near.reset(cx, cz, Math.min(32, Math.max(2, nearRadius)));
            far.reset(cx, cz, (radius + 15) / 16 + 1);
            Iterator<DhGroundObjectChunk> i = pending.values().iterator();
            while (i.hasNext()) {
                DhGroundObjectChunk c = i.next();
                if (!within(c.chunkX, c.chunkZ)) { pendingBytes -= wireBytes(c); i.remove(); }
            }
        }
    }
    boolean within(int cx, int cz) { return positioned && DhGroundObjectScan.within(cx, cz, x, z, radius); }
    long next() {
        int lane = ++turns & 3;
        if (lane == 0) {
            // One of eight existing lookups. Keep the other far turns, complete
            // page lane and live edge intact. No extra world or disk requests.
            if ((turns & 7) == 0 && serviceTicks > 0 && radius >= 384 && forward.moving()) {
                int ahead = (int)Math.min(radius - 64, forward.lead(serviceTicks));
                if (ahead > forward.lead(0) + 32) {
                    int i = leadPass++ & 7;
                    int lateral = (i >> 1) * ((i & 1) == 0 ? 16 : -16);
                    long key = forward.sampleChunk(ahead + ((i & 1) == 0 ? 32 : -16), lateral);
                    if (within(DhGroundObjectChunk.x(key), DhGroundObjectChunk.z(key))) return key;
                }
            }
            return far.next();
        }
        if (lane == 1 && forward.moving()) {
            long key = forward.liveEdge(livePass++, viewChunks, radius);
            if (within(DhGroundObjectChunk.x(key), DhGroundObjectChunk.z(key))) return key;
        }
        return lane == 2 ? forward.next(radius, near) : near.next();
    }
    static int wireBytes(DhGroundObjectChunk c) { return 1024 + DhGroundObjectCodec.encodedSize(c); }
    void timing(DhGroundObjectTiming timing) { serviceTicks = timing.ticks(); }
    boolean moving() { return forward.moving(); }

    double preparationScore(int cx, int cz) {
        return forward.preparationScore(cx * 16.0 + 8 - x, cz * 16.0 + 8 - z, serviceTicks);
    }
    double priority(int cx, int cz) {
        return forward.priority(cx * 16.0 + 8 - x, cz * 16.0 + 8 - z);
    }
    double distance(DhGroundObjectChunk c) { return priority(c.chunkX, c.chunkZ); }
    void offer(DhGroundObjectChunk c) {
        if (!within(c.chunkX, c.chunkZ)) return;
        long key = c.key();
        if (sent.getOrDefault(key, -1L) >= c.revision) return;
        DhGroundObjectChunk previous = pending.get(key);
        if (previous != null && previous.revision >= c.revision) return;
        if (previous != null) pendingBytes -= wireBytes(previous);
        pending.put(key, c); pendingBytes += wireBytes(c);
        while (pending.size() > MAX_PENDING || pendingBytes > MAX_PENDING_BYTES) {
            DhGroundObjectChunk farthest = null;
            for (DhGroundObjectChunk candidate : pending.values())
                if (farthest == null || distance(candidate) > distance(farthest)) farthest = candidate;
            if (farthest == null) break;
            pending.remove(farthest.key()); pendingBytes -= wireBytes(farthest);
        }
    }
    DhGroundObjectChunk take(int allowance) {
        DhGroundObjectChunk nearest = null;
        for (DhGroundObjectChunk c : pending.values())
            if (wireBytes(c) <= allowance && (nearest == null || (nearest.revision == 0 && c.revision > 0)
                    || ((nearest.revision == 0) == (c.revision == 0) && distance(c) < distance(nearest)))) nearest = c;
        if (nearest != null) { pending.remove(nearest.key()); pendingBytes -= wireBytes(nearest); }
        return nearest;
    }
    void delivered(DhGroundObjectChunk c) {
        sent.remove(c.key()); sent.put(c.key(), c.revision);
        while (sent.size() > MAX_SENT) {
            Iterator<Map.Entry<Long, Long>> i = sent.entrySet().iterator(); i.next(); i.remove();
        }
        sentThisTick += wireBytes(c);
    }
}
