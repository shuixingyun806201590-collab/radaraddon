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

    boolean pendingAtOrBefore(long tick) { return !pending.isEmpty() && pending.peekFirst().tick <= tick; }

    ChunkFreeImpact poll(ServerLevel level, Entity entity, ChunkFreeFlightTable table, long now) {
        // Wait for all targets of a segment, then select its nearest exact surface.
        while (!pending.isEmpty()) {
            long tick = pending.peekFirst().tick;
            boolean expired = now - tick > 10 || now < tick;
            boolean waiting = false;
            if (!expired) for (ChunkFreeShipRay ray : pending) {
                if (ray.tick != tick) break;
                var result = ray.request.result();
                if (result == null) { waiting = true; continue; }
                if (!result.hit() && ChunkFreePolicy.retryHull(result.status(),ray.attempts,ray.tick,now)) {
                    // Retry the original segment, never replace it with the round's current position.
                    // All retries share the existing world budget and original ten-tick deadline.
                    waiting = true;
                    if (table.shipRayBudget > 0) {
                        ray.request.cancel();
                        table.shipRayBudget--;
                        Object driver = VsPhysics.loadedShipById(level, BreadMissileVsSafety.launchShipId(entity));
                        ray.request = VsPhysics.retryNativeShip(level, driver, ray.request);
                        ray.attempts++;
                    }
                }
            }
            if (waiting) return null;
            com.yourname.radaraddon.vs2.NativeShipRayResult nearest = null;
            long nearestShip = 0;
            while (!pending.isEmpty() && pending.peekFirst().tick == tick) {
                var ray = pending.removeFirst();
                var request = ray.request;
                var result = request.result();
                request.cancel(); // Removed segments must not keep consuming physics work.
                if (expired || result == null) { unresolved++; expiredResults++; continue; }
                if (result.hit()) {
                    if (nearest == null || result.voxel().fraction() < nearest.voxel().fraction()) {
                        nearest = result; nearestShip = ray.target;
                    }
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
                return new ChunkFreeImpact(tick, voxel.fraction(),
                        new BlockHitResult(new Vec3(nearest.worldX(), nearest.worldY(), nearest.worldZ()),
                            Direction.UP, new BlockPos(voxel.x(), voxel.y(), voxel.z()), false), nearestShip,
                        new Vec3(nearest.localX(),nearest.localY(),nearest.localZ()));
            }
        }
        return null;
    }

    void cancel() {
        for (ChunkFreeShipRay ray : pending) ray.request.cancel();
        pending.clear();
    }

    void submit(ServerLevel level, Entity entity, Vec3 from, Vec3 to, long now, ChunkFreeFlightTable table) {
        // Even a stationary projectile can be crossed by a moving hull.
        if (pending.size() >= 16) { unresolved++; return; }
        long launch = BreadMissileVsSafety.launchShipId(entity);
        Object driver = VsPhysics.loadedShipById(level, launch);
        // The fingerprinted physics phase also handles static targets; carrier is the compatibility fallback.
        for (Object target : VsPhysics.rayShips(level, from, to)) {
            long id = VsPhysics.shipId(target);
            if (id == 0 || !BreadMissileVsSafety.fuzeTargetOk(entity, id)) continue;
            if (table.shipRayBudget <= 0 || pending.size() >= 16) { unresolved++; break; }
            table.shipRayBudget--;
            pending.addLast(new ChunkFreeShipRay(now, id, from, to, VsPhysics.traceNativeShip(level,
                    driver != null ? driver : VsPhysics.loadedShipById(level, id), id,
                    from.x, from.y, from.z, to.x, to.y, to.z)));
        }
    }
}
