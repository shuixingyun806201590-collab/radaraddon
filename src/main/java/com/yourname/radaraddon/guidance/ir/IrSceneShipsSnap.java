package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/** A single game tick's loaded VS membership and on-demand geometry, shared by all IR observations. */
public final class IrSceneShipsSnap {
    public final long tick;
    final double[] heat;
    private final long[] ids;
    private final Vec3[] centers;
    private final Vec3[] velocities;
    private final double[] halfWidths;

    public IrSceneShipsSnap(long tick, List<Object> ships) {
        this.tick = tick;
        int size = ships.size();
        ids = new long[size];
        centers = new Vec3[size];
        velocities = new Vec3[size];
        halfWidths = new double[size];
        heat = new double[size];
        Arrays.fill(halfWidths, Double.NaN);
        Arrays.fill(heat, Double.NaN);
        for (int i = 0; i < size; i++) {
            Object ship = ships.get(i);
            ids[i] = VsPhysics.shipId(ship);
            centers[i] = VsPhysics.worldPos(ship);
        }
    }

    public int size() {
        return ids.length;
    }

    public long id(int index) {
        return ids[index];
    }

    @Nullable
    public Vec3 position(int index) {
        return centers[index];
    }

    @Nullable
    public Vec3 position(long shipId) {
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] == shipId) return centers[i];
        }
        return null;
    }

    public Vec3 velocity(ServerLevel level, int index) {
        if (velocities[index] == null) velocities[index] = VsPhysics.linearVelocity(VsPhysics.loadedShipById(level, ids[index]));
        return velocities[index];
    }

    public double halfWidth(ServerLevel level, int index) {
        if (Double.isNaN(halfWidths[index])) {
            Object ship = VsPhysics.loadedShipById(level, ids[index]);
            AABB bounds = VsPhysics.worldBounds(ship);
            if (bounds == null) bounds = VsPhysics.localBounds(ship);
            double dx = bounds == null ? 10 : bounds.getXsize();
            double dz = bounds == null ? 10 : bounds.getZsize();
            halfWidths[index] = 0.5 * Math.max(validExtent(dx), validExtent(dz));
        }
        return halfWidths[index];
    }

    private static double validExtent(double size) {
        return Double.isFinite(size) && size >= 0 && size <= 4096 ? size : 10;
    }
}
