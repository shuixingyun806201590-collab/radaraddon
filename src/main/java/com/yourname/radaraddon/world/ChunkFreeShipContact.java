package com.yourname.radaraddon.world;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Bounded async hull fallback. A broadphase overlap alone never triggers a hit. */
final class ChunkFreeShipContact {
    private final ArrayDeque<ChunkFreeShipRay> pending = new ArrayDeque<>();
    long unresolved;
    long expiredResults, noDriver, incomplete;

    BlockHitResult poll(long now) {
        // Wait for all targets of a segment, then select its nearest exact surface.
        while (!pending.isEmpty()) {
            long tick = pending.peekFirst().tick;
            boolean expired = now - tick > 10 || now < tick;
            if (!expired) for (ChunkFreeShipRay ray : pending) {
                if (ray.tick != tick) break;
                if (ray.request.result() == null) return null;
            }
            com.yourname.radaraddon.vs2.NativeShipRayResult nearest = null;
            while (!pending.isEmpty() && pending.peekFirst().tick == tick) {
                var request = pending.removeFirst().request;
                var result = request.result();
                request.cancel(); // Removed segments must not keep consuming physics work.
                if (expired || result == null) { unresolved++; expiredResults++; continue; }
                if (result.hit()) {
                    if (nearest == null || result.voxel().fraction() < nearest.voxel().fraction()) nearest = result;
                } else if (!"miss".equals(result.status())) {
                    unresolved++;
                    switch (result.status()) {
                        case "expired" -> expiredResults++;
                        case "no-active-driver" -> noDriver++;
                        case "incomplete" -> incomplete++;
                        default -> { }
                    }
                }
            }
            if (nearest != null) {
                var voxel = nearest.voxel();
                return new BlockHitResult(new Vec3(nearest.worldX(), nearest.worldY(), nearest.worldZ()),
                        Direction.UP, new BlockPos(voxel.x(), voxel.y(), voxel.z()), false);
            }
        }
        return null;
    }

    void cancel() {
        for (ChunkFreeShipRay ray : pending) ray.request.cancel();
        pending.clear();
    }

    void submit(ServerLevel level, Entity entity, Vec3 from, Vec3 to, long now, ChunkFreeFlightTable table) {
        if (from.distanceToSqr(to) < 1.0e-12 || pending.size() >= 16) return;
        long launch = BreadMissileVsSafety.launchShipId(entity);
        Object driver = VsPhysics.loadedShipById(level, launch);
        // Static targets need an active carrier callback in VS 2.3. No force/wake or chunk tickets.
        for (Object target : VsPhysics.rayShips(level, from, to)) {
            long id = VsPhysics.shipId(target);
            if (id == 0 || !BreadMissileVsSafety.fuzeTargetOk(entity, id)) continue;
            if (table.shipRayBudget <= 0 || pending.size() >= 16) { unresolved++; break; }
            table.shipRayBudget--;
            pending.addLast(new ChunkFreeShipRay(now, VsPhysics.traceNativeShip(level,
                    driver != null ? driver : VsPhysics.loadedShipById(level, id), id,
                    from.x, from.y, from.z, to.x, to.y, to.z)));
        }
    }
}
