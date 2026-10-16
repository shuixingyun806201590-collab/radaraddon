package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * FX-03: how much of a living target the old blast loops can see. Pure samples and scale;
 * the ray test is the only level read. No remembered state.
 */
public final class LegacyBlastShield {
    private LegacyBlastShield() {}

    /**
     * World point the occlusion rays aim at. A fresh FX-02 face (read, not taken) wins,
     * otherwise the old corner guess, then the shipyard-to-world conversion. Null means
     * the caller deals no damage.
     */
    public static Vec3 center(ServerLevel level, Entity source, double x, double y, double z) {
        if (level == null) return null;
        Vec3 submitted = new Vec3(x, y, z);
        Vec3 raw = faceCenter(level, source, submitted);
        if (raw == null) raw = ImpactPoint.refine(level, source, submitted);
        if (raw == null) return null;
        return BlastWorldPoint.worldOrNull(level, raw);
    }

    /**
     * Block-entry blasts have no projectile, so there is no face snapshot. Aim at the block
     * centre in world space, and name that block as the cell a ray may end inside.
     */
    public static BlockCenter centerOfBlock(ServerLevel level, double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return new BlockCenter(null, null);
        BlockPos ignore = BlockPos.containing(x, y, z);
        if (level == null) return new BlockCenter(null, ignore);
        Vec3 local = new Vec3(ignore.getX() + 0.5, ignore.getY() + 0.5, ignore.getZ() + 0.5);
        return new BlockCenter(BlastWorldPoint.worldOrNull(level, local), ignore);
    }

    /** 0 when nothing is visible, 1 when every sample reaches {@code center}. */
    public static float seen(ServerLevel level, Vec3 center, Entity entity) {
        return seen(level, center, entity, null);
    }

    /**
     * Same as {@link #seen(ServerLevel, Vec3, Entity)}. A ray whose first hit is {@code ignore}
     * still counts as visible: the aim point sits inside that cell, so hitting it means the
     * path in front was clear.
     */
    public static float seen(ServerLevel level, Vec3 center, Entity entity, @Nullable BlockPos ignore) {
        if (level == null || center == null || entity == null) return 0f;
        AABB box = entity.getBoundingBox();
        if (box == null) return 0f;
        double[] pts = samples(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
        int n = pts.length / 3;
        if (n <= 0) return 0f;
        int visible = 0;
        for (int i = 0; i < n; i++) {
            Vec3 from = new Vec3(pts[i * 3], pts[i * 3 + 1], pts[i * 3 + 2]);
            WorldShipRayHit hit = WorldShipRayClip.clip(level, from, center, 0L);
            if (hit != null && reaches(hit, ignore)) visible++;
        }
        return visible / (float) n;
    }

    /** World aim point, plus the block cell a ray is allowed to hit first. */
    public record BlockCenter(@Nullable Vec3 point, @Nullable BlockPos ignore) {}

    /** Up to 27 points on the box, each axis clamped to 2..3, pulled 0.05 in from the faces. */
    public static double[] samples(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        int nx = samplesOn(maxX - minX);
        int ny = samplesOn(maxY - minY);
        int nz = samplesOn(maxZ - minZ);
        double[] out = new double[nx * ny * nz * 3];
        int i = 0;
        for (int ix = 0; ix < nx; ix++) {
            double x = axis(minX, maxX, nx, ix);
            for (int iy = 0; iy < ny; iy++) {
                double y = axis(minY, maxY, ny, iy);
                for (int iz = 0; iz < nz; iz++) {
                    out[i++] = x;
                    out[i++] = y;
                    out[i++] = axis(minZ, maxZ, nz, iz);
                }
            }
        }
        return out;
    }

    /** {@code seen <= 0} deals nothing; otherwise the old amount times the visible fraction. */
    public static double scale(double amount, float seen) {
        if (!(seen > 0f) || !Double.isFinite(amount)) return 0;
        return amount * seen;
    }

    private static boolean reaches(WorldShipRayHit hit, BlockPos ignore) {
        if (hit.miss()) return true;
        BlockPos pos = hit.blockPos();
        return ignore != null && pos != null && pos.equals(ignore);
    }

    private static Vec3 faceCenter(ServerLevel level, Entity source, Vec3 submitted) {
        if (source == null) return null;
        ImpactSnapshot snap = ImpactSnapshots.peek(source, level.getGameTime());
        if (snap == null || snap.hit() == null || snap.face() == null || snap.blockPos() == null) return null;
        Object ship = VsPhysics.shipAt(level, snap.blockPos());
        boolean worldEntry = ship != null && VsPhysics.shipAt(level, BlockPos.containing(submitted)) == null;
        return ImpactIncident.centerFor(snap, submitted, worldEntry,
                p -> VsPhysics.pointToLocal(ship, p, false),
                p -> VsPhysics.pointToWorld(ship, p, false));
    }

    private static int samplesOn(double edge) {
        int n = (int) Math.ceil(2.0 * edge);
        if (n < 2) return 2;
        if (n > 3) return 3;
        return n;
    }

    private static double axis(double min, double max, int n, int i) {
        double lo = min + 0.05;
        double hi = max - 0.05;
        if (!(hi > lo)) return (min + max) * 0.5;
        if (n <= 1) return (lo + hi) * 0.5;
        return lo + (hi - lo) * (double) i / (double) (n - 1);
    }
}
