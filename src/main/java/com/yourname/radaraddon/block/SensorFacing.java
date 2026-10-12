package com.yourname.radaraddon.block;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

/** Horizontal facing for sensor blocks that now use directional bread models. */
final class SensorFacing {
    static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    private SensorFacing() {}

    static BlockState placed(BlockState defaultState, BlockPlaceContext ctx) {
        return defaultState.setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    static BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    static BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    static void add(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    static BlockState north(StateDefinition<Block, BlockState> definition) {
        return definition.any().setValue(FACING, Direction.NORTH);
    }
}
