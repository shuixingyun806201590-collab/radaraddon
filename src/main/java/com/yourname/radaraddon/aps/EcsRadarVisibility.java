package com.yourname.radaraddon.aps;

import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.radar.SensorRf;
import com.yourname.radaraddon.vs2.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;

/** Conservative loaded-data visibility for ECS measurements. Does not acquire chunk tickets. */
public final class EcsRadarVisibility {
    private EcsRadarVisibility() {}

    public static boolean detects(ScanContext ctx, Vec3 target) {
        return detects(ctx, target, Long.MIN_VALUE);
    }

    /**
     * ECS-2 air platforms: the measured point is on a VS ship, so that ship's own hull is the echo, not an obstacle.
     * @param targetShip ship id excluded from the occlusion ray, or {@code Long.MIN_VALUE} for none
     */
    public static boolean detects(ScanContext ctx, Vec3 target, long targetShip) {
        if (ctx == null || !EcsRadarMemory.finite(target) || !ctx.inRange(target)
                || !ctx.targetVisible(target) || !ctx.inSector(target)) return false;
        Vec3 ray = target.subtract(ctx.origin);
        if (ray.lengthSqr() < 1) return false;
        // Exit the feed face, but do not ignore the rest of our own ship.
        Vec3 start = ctx.origin.add(ray.normalize().scale(.6));
        if (!loadedPath(ctx.level, start, target)) return false;
        ArrayList<WorldShipRayTarget> ships = new ArrayList<>();
        for (Object ship : VsPhysics.rayShips(ctx.level, start, target)) {
            long id = VsPhysics.shipId(ship);
            if (id == targetShip) continue;
            ships.add(new WorldShipRayTarget(ship, id, VsPhysics.worldBounds(ship)));
        }
        WorldShipRayCheck hit = WorldShipRayClip.clipMunition(ctx.level, start, target, Long.MIN_VALUE, ships);
        if (!hit.complete() || !hit.hit().miss()) return false;
        return SensorRf.detect(ctx.level, ctx.origin, target, SensorRf.lambdaGhz(ctx.freqGhz));
    }

    static boolean loadedPath(ServerLevel level, Vec3 a, Vec3 b) {
        int x = Mth.floor(a.x) >> 4, z = Mth.floor(a.z) >> 4;
        int endX = Mth.floor(b.x) >> 4, endZ = Mth.floor(b.z) >> 4;
        double dx = b.x - a.x, dz = b.z - a.z;
        int sx = Double.compare(dx, 0), sz = Double.compare(dz, 0);
        double tx = sx == 0 ? Double.POSITIVE_INFINITY : (((x + (sx > 0 ? 1 : 0)) * 16.0) - a.x) / dx;
        double tz = sz == 0 ? Double.POSITIVE_INFINITY : (((z + (sz > 0 ? 1 : 0)) * 16.0) - a.z) / dz;
        double stepx = sx == 0 ? Double.POSITIVE_INFINITY : 16 / Math.abs(dx);
        double stepz = sz == 0 ? Double.POSITIVE_INFINITY : 16 / Math.abs(dz);
        for (int n = 0; n < 512; n++) {
            if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            if (x == endX && z == endZ) return true;
            if (Math.abs(tx - tz) < 1e-10) {
                if (level.getChunkSource().getChunkNow(x + sx, z) == null
                        || level.getChunkSource().getChunkNow(x, z + sz) == null) return false;
                x += sx; z += sz; tx += stepx; tz += stepz;
            } else if (tx < tz) { x += sx; tx += stepx; }
            else { z += sz; tz += stepz; }
        }
        return false;
    }
}
