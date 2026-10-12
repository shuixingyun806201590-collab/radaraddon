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
        java.util.Set<Long> desired = new java.util.HashSet<>();
        AmmoBaseHeightService.prefetch(level, position, velocity);
        long last = Long.MIN_VALUE;
        for (int sample = 0; sample <= 8; sample++) {
            double t = sample * .25;
            Vec3 point = position.add(velocity.scale(t)).add(0, .5 * gravityY * t * t, 0);
            if (Math.abs(point.x) > 3e7 || Math.abs(point.z) > 3e7) break;
            ChunkPos chunk = new ChunkPos((int)Math.floor(point.x) >> 4, (int)Math.floor(point.z) >> 4);
            if (!AmmoTerrainProvider.needsPrecisePreparation(level, point, allowApproximate)) continue;
            if (chunk.toLong() == last) continue;
            last = chunk.toLong();
            desired.add(last);
            AmmoChunkLeases.request(level, id, chunk, LeasePurpose.PREPARATION);
        }
        AmmoChunkLeases.retain(level, id, LeasePurpose.PREPARATION, desired);
    }
}
