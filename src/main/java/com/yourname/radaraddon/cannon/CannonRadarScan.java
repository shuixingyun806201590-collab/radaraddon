package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Server-thread only. Visit existing block entities, never load chunks or construct missing entities. */
final class CannonRadarScan {
    // Cache at most 64 immutable hull samples per live level,
    // replace after five ticks, evict oldest first. No gun, ship, chunk or level references in values.
    private static final int CACHE_SIZE = 64;
    private static final Map<ServerLevel, Long2ObjectLinkedOpenHashMap<CannonRadarSample>> CACHE = new WeakHashMap<>();
    static final CannonRadarSnapshot EMPTY = new CannonRadarSnapshot(null, 0, Vec3.ZERO, List.of());
    private final long shipId;
    private final List<CannonRadarEntry> guns = new ArrayList<>();

    CannonRadarScan(long shipId) {
        this.shipId = shipId;
    }

    void include(long owner, CannonRadarEntry entry) {
        if (owner == shipId && owner > 0) guns.add(entry);
    }

    CannonRadarSnapshot finish(Vec3 center) {
        guns.sort(Comparator.comparingLong(g -> g.pos().asLong()));
        return new CannonRadarSnapshot(null, shipId, center, guns);
    }

    static CannonRadarSnapshot scan(ServerLevel level, Object ship) {
        long id = VsPhysics.shipId(ship);
        if (id <= 0 || !VsPhysics.isShipInDimension(level, ship)) return EMPTY;
        var cache = CACHE.computeIfAbsent(level, key -> new Long2ObjectLinkedOpenHashMap<>());
        long now = level.getGameTime();
        var old = cache.get(id);
        if (old != null && now >= old.time() && now - old.time() < 5) return old.picture();

        var center = VsPhysics.centerOfMassInShip(ship);
        if (!finite(center)) {
            var bounds = VsPhysics.localBounds(ship);
            center = bounds == null ? null : bounds.getCenter();
        }
        if (!finite(center)) return EMPTY;
        var result = new CannonRadarScan(id);
        // Follow the hull's actual active chunks (including detached wings), never a radius around the radar.
        for (long key : VsPhysics.activeChunks(ship)) {
            var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
            if (chunk == null) continue;
            for (var be : chunk.getBlockEntities().values()) {
                if (!(be instanceof AircraftCannonBlockEntity gun) || gun.isRemoved() || gun.getLevel() != level
                        || !(gun.getBlockState().getBlock() instanceof AircraftCannonBlock)) continue;
                var pos = gun.getBlockPos();
                var owner = VsPhysics.shipAt(level, pos);
                if (owner != ship) continue;
                result.include(VsPhysics.shipId(owner), new CannonRadarEntry(pos, gun.profile,
                        gun.getBlockState().getValue(AircraftCannonBlock.FACING), gun.localMuzzle(),
                        gun.convergenceMeters(), gun.rounds(), gun.nextAmmo(), gun.heat(), gun.cooling()));
            }
        }
        var picture = result.finish(center);
        cache.putAndMoveToLast(id, new CannonRadarSample(now, picture));
        if (cache.size() > CACHE_SIZE) cache.removeFirst();
        return picture;
    }

    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z);
    }
}

record CannonRadarSample(long time, CannonRadarSnapshot picture) {}
