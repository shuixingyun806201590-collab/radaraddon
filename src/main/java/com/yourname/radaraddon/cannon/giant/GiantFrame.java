package com.yourname.radaraddon.cannon.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * ROT-2b: the gun's grid placed in the world. origin = the loader's front-centre cell (0,0,0) (the master casing);
 * forward = the way the barrels point (horizontal). Gun-local x = right (forward.getClockWise()), y = up, z = backward.
 * Top-level record.
 */
public record GiantFrame(BlockPos origin, Direction forward) {

    public Direction right() {
        return forward.getClockWise();
    }

    public Direction back() {
        return forward.getOpposite();
    }

    public BlockPos pos(GiantCell c) {
        return pos(c.cx(), c.cy(), c.z());
    }

    public BlockPos pos(int cx, int cy, int z) {
        Direction r = right(), b = back();
        return origin.offset(r.getStepX() * cx + b.getStepX() * z, cy, r.getStepZ() * cx + b.getStepZ() * z);
    }

    public GiantCell cell(BlockPos p) {
        int dx = p.getX() - origin.getX(), dy = p.getY() - origin.getY(), dz = p.getZ() - origin.getZ();
        Direction r = right(), b = back();
        return new GiantCell(dx * r.getStepX() + dz * r.getStepZ(), dy, dx * b.getStepX() + dz * b.getStepZ());
    }

    /** A point in gun-local blocks (origin = the centre of cell (0,0,0)) in world coordinates. */
    public Vec3 point(double x, double y, double z) {
        Direction r = right(), b = back();
        return new Vec3(origin.getX() + .5 + r.getStepX() * x + b.getStepX() * z, origin.getY() + .5 + y,
                origin.getZ() + .5 + r.getStepZ() * x + b.getStepZ() * z);
    }

    public Vec3 forwardVec() {
        return new Vec3(forward.getStepX(), 0, forward.getStepZ());
    }

    /** Model yaw (deg, about +Y) that turns a north-facing model to face forward. */
    public float modelYaw() {
        return 180f - forward.toYRot();
    }
}
