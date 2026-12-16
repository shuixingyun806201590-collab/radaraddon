package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.dh.DhPoiServer;
import com.yourname.radaraddon.dhground.DhGroundObjectServer;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Every acquired or pending chunk is retired through the same backend and world that accepted it. */
final class CampaignFarLease {
    private final UUID owner;
    private final Set<Long> chunks = new LinkedHashSet<>();
    private ServerLevel level;
    private final boolean nativeDh;
    private boolean construction;

    CampaignFarLease(UUID owner, boolean nativeDh) { this.owner = owner; this.nativeDh = nativeDh; }

    boolean prepare(ServerLevel requested, long chunk) {
        if (level != null && level != requested) release();
        if (level == null) { level = requested; construction = CampaignConstruction.enabled(requested); }
        chunks.add(chunk);
        if (construction) return CampaignConstruction.prepare(level, owner, chunk);
        return nativeDh ? DhPoiServer.prepareChunk(level, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), owner)
                : DhGroundObjectServer.prepareChunk(level, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), owner);
    }

    boolean any() { return !chunks.isEmpty(); }
    boolean holds(long chunk) { return chunks.contains(chunk); }

    void release(long chunk) {
        if (level == null || !chunks.remove(chunk)) return;
        if (construction) CampaignConstruction.release(level, owner, chunk);
        else if (nativeDh) DhPoiServer.releasePrepared(level, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), owner);
        else DhGroundObjectServer.releasePrepared(level, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), owner);
        if (chunks.isEmpty()) level = null;
    }

    // A distance re-sort can keep the same first chunk while replacing all its neighbours.
    // Retain only the first batch so those stale probes cannot accumulate behind the active ticket.
    void retainFirst(java.util.List<Long> order) {
        int end = Math.min(order.size(), 4);
        for (long key : Set.copyOf(chunks)) {
            int i = 0;
            while (i < end && order.get(i) != key) i++;
            if (i == end) release(key);
        }
    }

    void release() {
        for (long chunk : Set.copyOf(chunks)) release(chunk);
    }
}
