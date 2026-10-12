package com.yourname.radaraddon.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 舵轮/车钟盘面坐标系。必须独立顶层类，禁止 {@code BridgeControlDragClient$DialFrame}。
 */
public final class BridgeDialFrame {
    public final Vec3 center;
    public final Vec3 right;
    public final Vec3 up;
    public final Vec3 normal;
    public final double maxRadius;

    public BridgeDialFrame(Vec3 center, Vec3 right, Vec3 up, Vec3 normal, double maxRadius) {
        this.center = center;
        this.right = right;
        this.up = up;
        this.normal = normal;
        this.maxRadius = maxRadius;
    }

    public static BridgeDialFrame resolve(Level level, BlockPos pos, Direction facing,
                                          double mx, double my, double mz, double maxRadius) {
        Vec3 c = BridgeControlDragClient.modelToWorld(level, pos, facing, mx, my, mz);
        Vec3 r = BridgeControlDragClient.modelToWorld(level, pos, facing, mx + 16.0, my, mz).subtract(c);
        Vec3 u = BridgeControlDragClient.modelToWorld(level, pos, facing, mx, my + 16.0, mz).subtract(c);
        if (r.lengthSqr() < 1e-8 || u.lengthSqr() < 1e-8) return null;
        r = r.normalize();
        u = u.normalize();
        Vec3 n = r.cross(u);
        if (n.lengthSqr() < 1e-8) {
            n = Vec3.atLowerCornerOf(facing.getNormal());
        } else {
            n = n.normalize();
        }
        Vec3 faceNw = BridgeControlDragClient.modelToWorld(level, pos, facing, mx, my, mz - 16)
                .subtract(BridgeControlDragClient.modelToWorld(level, pos, facing, mx, my, mz));
        if (faceNw.lengthSqr() > 1e-8 && n.dot(faceNw.normalize()) < 0) {
            n = n.scale(-1);
            r = r.scale(-1);
        }
        return new BridgeDialFrame(c, r, u, n, maxRadius);
    }

    public BridgeDialHit raycast(Vec3 origin, Vec3 dir, double maxDist) {
        return raycastThick(origin, dir, maxDist, 0.08);
    }

    /** 射线是否靠近盘面轴线圆柱（整块舵机都能瞄到） */
    public boolean nearAxis(Vec3 origin, Vec3 dir, double maxDist, double radius, double halfDepth) {
        Vec3 w0 = origin.subtract(center);
        Vec3 dFlat = dir.subtract(normal.scale(dir.dot(normal)));
        Vec3 wFlat = w0.subtract(normal.scale(w0.dot(normal)));
        double denom = dFlat.lengthSqr();
        double t;
        if (denom < 1e-8) {
            t = Mth.clamp(-w0.dot(dir) / Math.max(1e-8, dir.lengthSqr()), 0, maxDist);
        } else {
            t = Mth.clamp(-wFlat.dot(dFlat) / denom, 0, maxDist);
        }
        Vec3 p = origin.add(dir.scale(t));
        Vec3 d = p.subtract(center);
        double axial = Math.abs(d.dot(normal));
        if (axial > halfDepth) return false;
        double lx = d.dot(right);
        double ly = d.dot(up);
        return lx * lx + ly * ly <= radius * radius;
    }

    /** 盘面加厚：射线穿过舵轮厚度任一处都算命中 */
    public BridgeDialHit raycastThick(Vec3 origin, Vec3 dir, double maxDist, double halfDepth) {
        double denom = dir.dot(normal);
        if (Math.abs(denom) < 1e-5) {
            Vec3 w = origin.subtract(center);
            double along = -w.dot(normal);
            Vec3 closest = origin.add(dir.scale(Mth.clamp(
                    -w.subtract(normal.scale(along)).dot(dir) / Math.max(1e-8, dir.lengthSqr()),
                    0, maxDist)));
            Vec3 d = closest.subtract(center);
            double axial = d.dot(normal);
            if (Math.abs(axial) > halfDepth + 0.25) return null;
            double lx = d.dot(right);
            double ly = d.dot(up);
            if (lx * lx + ly * ly > maxRadius * maxRadius) return null;
            float deg = (float) Math.toDegrees(Math.atan2(lx, ly));
            return new BridgeDialHit(lx, ly, deg);
        }
        double tPlane = center.subtract(origin).dot(normal) / denom;
        BridgeDialHit best = null;
        double bestR2 = Double.MAX_VALUE;
        int steps = Math.max(3, (int) Math.ceil(halfDepth / 0.12) * 2 + 1);
        for (int i = 0; i < steps; i++) {
            double depth = -halfDepth + (2.0 * halfDepth) * i / (steps - 1);
            double t = tPlane + depth / denom;
            if (t < 0.05 || t > maxDist) continue;
            Vec3 hit = origin.add(dir.scale(t));
            Vec3 d = hit.subtract(center);
            double lx = d.dot(right);
            double ly = d.dot(up);
            double r2 = lx * lx + ly * ly;
            if (r2 > maxRadius * maxRadius) continue;
            if (r2 < bestR2) {
                bestR2 = r2;
                best = new BridgeDialHit(lx, ly, (float) Math.toDegrees(Math.atan2(lx, ly)));
            }
        }
        return best;
    }
}
