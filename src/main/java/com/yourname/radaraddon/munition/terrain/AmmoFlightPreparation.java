package com.yourname.radaraddon.munition.terrain;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Bounded two-second coarse preparation, once per munition every five ticks. No world ray or blocking load. */
public final class AmmoFlightPreparation {
    private AmmoFlightPreparation() {}
    public static void prepare(ServerLevel level, UUID id, Vec3 position, Vec3 velocity,
                               double gravityY, boolean allowApproximate) {
        prepare(level,id,position,velocity,gravityY,allowApproximate,false);
    }
    public static void prepare(ServerLevel level, UUID id, Vec3 position, Vec3 velocity,
                               double gravityY, boolean allowApproximate, boolean chunkFree) {
        java.util.Set<Long> desired = new java.util.HashSet<>();
        AmmoBaseHeightService.prefetch(level, position, velocity);
        long last = Long.MIN_VALUE;
        for (int sample = 0; sample <= 8; sample++) {
            double t = sample * .25;
            Vec3 point = position.add(velocity.scale(t)).add(0, .5 * gravityY * t * t, 0);
            if (Math.abs(point.x) > 3e7 || Math.abs(point.z) > 3e7) break;
            ChunkPos chunk = new ChunkPos((int)Math.floor(point.x) >> 4, (int)Math.floor(point.z) >> 4);
            // The sweep already has an ungenerated-column rule. Generating that column in preparation
            // can switch it back to a pending exact query while the same shot is crossing it.
            if (chunkFree && com.yourname.radaraddon.world.ChunkDemand.ungeneratedForFlight(level,chunk.x,chunk.z)) continue;
            if (!AmmoTerrainProvider.needsPrecisePreparation(level, point, allowApproximate)) continue;
            if (chunk.toLong() == last) continue;
            last = chunk.toLong();
            desired.add(last);
            AmmoChunkLeases.request(level, id, chunk, LeasePurpose.PREPARATION);
        }
        AmmoChunkLeases.retain(level, id, LeasePurpose.PREPARATION, desired);
    }
}
