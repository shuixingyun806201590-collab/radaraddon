package com.yourname.radaraddon.guidance;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 航迹快照。必须顶层 record：{@code TrackFile$Track} 会在制导 tick 下 CNF。
 */
public record TrackFileSnap(
        long trackId,
        long shipId,
        TrackFileSource source,
        Vec3 pos,
        Vec3 vel,
        double dx, double dy, double dz,
        @Nullable BlockPos emitterPos,
        boolean radiatingSource,
        boolean illuminated,
        long lastUpdateGameTime,
        ResourceKey<Level> dimension
) {
    public TrackFileSnap withKinematics(Vec3 p, Vec3 v, double dx, double dy, double dz, long gt) {
        return new TrackFileSnap(trackId, shipId, source, p, v, dx, dy, dz,
                emitterPos, radiatingSource, illuminated, gt, dimension);
    }

    public TrackFileSnap withEmitter(@Nullable BlockPos emitter, boolean radiating) {
        return new TrackFileSnap(trackId, shipId, source, pos, vel, dx, dy, dz,
                emitter, radiating, illuminated, lastUpdateGameTime, dimension);
    }

    public TrackFileSnap withIlluminated(boolean on) {
        return new TrackFileSnap(trackId, shipId, source, pos, vel, dx, dy, dz,
                emitterPos, radiatingSource, on, lastUpdateGameTime, dimension);
    }

    public Vec3 predictedPos(long gameTime) {
        if (pos == null) return Vec3.ZERO;
        if (vel == null || vel.lengthSqr() < 1e-12) return pos;
        double dt = Math.max(0, gameTime - lastUpdateGameTime) / 20.0;
        dt = Math.min(dt, 3.0);
        return pos.add(vel.scale(dt));
    }
}
