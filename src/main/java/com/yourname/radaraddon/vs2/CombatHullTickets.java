package com.yourname.radaraddon.vs2;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/** Server-thread leases on the participating hull's fixed shipyard voxel columns.
 * VS 2.3.0-beta.10 feeds ticking, ticketed columns to ShipData.onLoadChunk.
 * Its own viewer ticket may come and go independently. No world-space positions or watchers are needed. */
public final class CombatHullTickets {
    private static final int REFRESH = 20;
    private static final int TIMEOUT = 80;
    // 33 - 2 = 31, the entity-ticking level used by VS's updateChunkForced.
    private static final int RADIUS = 2;
    private static final TicketType<Long> TICKET =
            TicketType.create("radaraddon_combat_hull", Long::compare, TIMEOUT);
    private static final Map<ServerLevel, Map<Long, CombatHullTickets>> BY_LEVEL = new IdentityHashMap<>();

    private final Set<Long> chunks = new HashSet<>();
    private long lastRefresh = Long.MIN_VALUE;

    private CombatHullTickets() {}

    /** True once all active shipyard columns have been requested. The engine loads them asynchronously. */
    public static boolean retain(ServerLevel level, Object ship) {
        checkThread(level);
        long id = VsPhysics.shipId(ship);
        if (id <= 0) return false;
        if (!VsPhysics.isShipInDimension(level, ship)) {
            release(level, id);
            return false;
        }
        long now = level.getGameTime();
        Map<Long, CombatHullTickets> byShip = BY_LEVEL.get(level);
        CombatHullTickets lease = byShip == null ? null : byShip.get(id);
        if (lease != null && lease.lastRefresh != Long.MIN_VALUE
                && now >= lease.lastRefresh && now - lease.lastRefresh < REFRESH) return true;

        long[] active = VsPhysics.activeChunks(ship);
        Set<Long> next = new HashSet<>();
        for (long key : active) {
            ChunkPos pos = new ChunkPos(key);
            BlockPos center = new BlockPos(pos.getMiddleBlockX(), 0, pos.getMiddleBlockZ());
            if (!VsPhysics.inChunkClaim(ship, pos.x, pos.z) || !VsPhysics.isShipyardBlock(level, center)) {
                release(level, id);
                return false;
            }
            next.add(key);
        }
        if (next.isEmpty()) {
            release(level, id);
            return false;
        }
        if (lease == null) {
            byShip = BY_LEVEL.computeIfAbsent(level, unused -> new HashMap<>());
            lease = new CombatHullTickets();
            byShip.put(id, lease);
        }
        // Add first. Each ticket is owned by this ship id and expires even if an owner stops renewing.
        ServerChunkCache cache = level.getChunkSource();
        for (long key : next) {
            cache.addRegionTicket(TICKET, new ChunkPos(key), RADIUS, id);
            lease.chunks.add(key);
        }
        Iterator<Long> old = lease.chunks.iterator();
        while (old.hasNext()) {
            long key = old.next();
            if (!next.contains(key)) {
                cache.removeRegionTicket(TICKET, new ChunkPos(key), RADIUS, id);
                old.remove();
            }
        }
        // ServerLevel otherwise stops ticking block entities after 300 empty ticks in an arena-only dimension.
        if (level.players().isEmpty()) level.resetEmptyTime();
        lease.lastRefresh = now;
        return true;
    }

    /** The normal removal guard must not convert this lease into vanilla's indefinite FORCED ticket. */
    public static boolean isLeaseTicket(TicketType<?> type) {
        return type == TICKET;
    }

    public static void release(ServerLevel level, long shipId) {
        checkThread(level);
        Map<Long, CombatHullTickets> byShip = BY_LEVEL.get(level);
        if (byShip == null) return;
        CombatHullTickets lease = byShip.get(shipId);
        if (lease == null) return;
        for (long key : lease.chunks) {
            level.getChunkSource().removeRegionTicket(TICKET, new ChunkPos(key), RADIUS, shipId);
        }
        byShip.remove(shipId);
        if (byShip.isEmpty()) BY_LEVEL.remove(level);
    }

    public static void clear(ServerLevel level) {
        checkThread(level);
        Map<Long, CombatHullTickets> byShip = BY_LEVEL.get(level);
        if (byShip == null) return;
        for (long id : Set.copyOf(byShip.keySet())) release(level, id);
    }

    private static void checkThread(ServerLevel level) {
        if (!level.getServer().isSameThread()) {
            throw new IllegalStateException("VS combat hull tickets require the server thread");
        }
    }
}
