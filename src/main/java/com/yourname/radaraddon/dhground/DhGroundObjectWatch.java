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
    private double forwardX, forwardZ;
    private int aheadIndex, aheadX, aheadZ;
    private boolean renewPending;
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
        double dx = x - this.x, dz = z - this.z;
        if (!positioned || dx * dx + dz * dz > 4096) {
            forwardX = forwardZ = 0;
            aheadIndex = 0;
        } else {
            forwardX = forwardX * .75 + dx * .25;
            forwardZ = forwardZ * .75 + dz * .25;
        }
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
        if (lane == 0) return far.next();
        // Spend one existing scan slot in four on a complete 64-block page along actual travel.
        // Never take coordinates from the client. The caller enforces the same interest circle.
        double speed2 = forwardX * forwardX + forwardZ * forwardZ;
        if (lane != 2 || speed2 < .25 || radius < 320) return near.next();
        int cell = aheadIndex & 15;
        if (cell == 0) {
            int pages = Math.min(12, (radius - 256) / 64 + 1);
            double along = (224 + 64 * ((aheadIndex >>> 4) % pages)) / Math.sqrt(speed2);
            aheadX = (int) Math.floor((x + forwardX * along) / 64) * 4;
            aheadZ = (int) Math.floor((z + forwardZ * along) / 64) * 4;
        }
        aheadIndex++;
        int cx = aheadX + (cell >> 2), cz = aheadZ + (cell & 3);
        return within(cx, cz) ? DhGroundObjectChunk.key(cx, cz) : near.next();
    }
    static int wireBytes(DhGroundObjectChunk c) { return 1024 + DhGroundObjectCodec.encodedSize(c); }
    double distance(DhGroundObjectChunk c) {
        double dx = c.chunkX * 16.0 + 8 - x, dz = c.chunkZ * 16.0 + 8 - z;
        return dx * dx + dz * dz;
    }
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
            if (wireBytes(c) <= allowance && (nearest == null || distance(c) < distance(nearest))) nearest = c;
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
