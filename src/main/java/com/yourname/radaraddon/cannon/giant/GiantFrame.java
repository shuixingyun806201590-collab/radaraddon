package com.yourname.radaraddon.cannon.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.function.BiPredicate;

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

    /** All 66 exposed loader faces. Wiring stays in the block grid even while the ship turns. */
    boolean powered(BiPredicate<BlockPos, Direction> signal) {
        Direction right = right(), back = back();
        for (int i = -1; i <= 1; i++) {
            for (int z = 0; z < GiantRules.RL; z++) {
                if (signal.test(pos(2, i, z), right) || signal.test(pos(-2, i, z), right.getOpposite())
                        || signal.test(pos(i, 2, z), Direction.UP) || signal.test(pos(i, -2, z), Direction.DOWN)) return true;
            }
            for (int j = -1; j <= 1; j++) {
                if (signal.test(pos(i, j, -1), forward) || signal.test(pos(i, j, GiantRules.RL), back)) return true;
            }
        }
        return false;
    }

    /** A point in the loader's frame, relative to the centre of cell (0,0,0). */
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
