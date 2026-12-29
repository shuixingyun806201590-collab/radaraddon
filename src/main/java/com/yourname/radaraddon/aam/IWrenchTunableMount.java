package com.yourname.radaraddon.aam;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** All bounds/points are relative to the unshifted block centre, in block units. */
public interface IWrenchTunableMount {
    default AABB mountBounds(BlockState state) {
        var shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        return (shape.isEmpty() ? new AABB(BlockPos.ZERO) : shape.bounds()).move(-.5, -.5, -.5);
    }
    @Nullable default AABB embeddedBounds(BlockState state) { return null; }
    @Nullable default Vec3 muzzleOffset(BlockState state) { return null; }
    default boolean syncCollision() { return false; }
    default boolean syncMuzzle() { return false; }
    default int range(BlockState state, Direction.Axis axis) { return axis == facing(state).getAxis() ? 24 : 12; }

    static Direction facing(BlockState state) {
        if (state.hasProperty(BlockStateProperties.FACING)) return state.getValue(BlockStateProperties.FACING);
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        return Direction.NORTH;
    }

    static Direction right(Direction forward) {
        return forward.getAxis().isVertical() ? Direction.EAST : forward.getClockWise();
    }

    /** Front/back in signed pixels, width and height as pixel half-extents. */
    static AABB axial(BlockState state, double back, double front, double width, double height) {
        Direction dir = facing(state);
        Vec3 forward = Vec3.atLowerCornerOf(dir.getNormal());
        Vec3 right = Vec3.atLowerCornerOf(right(dir).getNormal());
        Vec3 edge = right.scale(width).add(right.cross(forward).scale(height));
        return new AABB(forward.scale(back).subtract(edge).scale(1/16d), forward.scale(front).add(edge).scale(1/16d));
    }
}
