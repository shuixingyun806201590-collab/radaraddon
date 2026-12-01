package com.yourname.radaraddon.quad;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class QuadSlots {
    // Centres of the V11 octagons, in model texels.
    private static final double OFFSET = 3.76 / 16.0;
    private QuadSlots() {}

    public static Direction right(Direction facing) {
        return facing.getAxis().isVertical() ? Direction.EAST : facing.getCounterClockWise();
    }
    public static Direction up(Direction facing) {
        if (facing == Direction.UP) return Direction.NORTH;
        if (facing == Direction.DOWN) return Direction.SOUTH;
        return Direction.UP;
    }
    public static Vec3 vector(Direction dir) { return Vec3.atLowerCornerOf(dir.getNormal()); }
    public static int slot(Direction facing, BlockPos pos, Vec3 hit) {
        Vec3 p = hit.subtract(Vec3.atCenterOf(pos));
        return (p.dot(vector(right(facing))) >= 0 ? 1 : 0) + (p.dot(vector(up(facing))) < 0 ? 2 : 0);
    }
    public static double x(int slot) { return (slot & 1) == 0 ? -OFFSET : OFFSET; }
    public static double y(int slot) { return (slot & 2) == 0 ? OFFSET : -OFFSET; }
    public static Vec3 center(BlockPos pos, Direction facing, int slot) {
        return Vec3.atCenterOf(pos).add(vector(right(facing)).scale(x(slot))).add(vector(up(facing)).scale(y(slot)));
    }
}
