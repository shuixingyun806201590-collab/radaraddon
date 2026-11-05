package com.yourname.radaraddon.heliircm;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** A normal single-anchor block, placed on a built airframe like the existing pod block. */
public class HeliIrcmMountBlock extends HorizontalDirectionalBlock {
    public HeliIrcmMountBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        if (VsPhysics.isLiveLevel(level) && !level.isClientSide) HeliIrcmService.clearAll();
        super.onPlace(state, level, pos, oldState, moving);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (VsPhysics.isLiveLevel(level) && !level.isClientSide) HeliIrcmService.clearAll();
        super.onRemove(state, level, pos, newState, moving);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        BlockState reflected = rotate(state, mirror.getRotation(state.getValue(FACING)));
        if (mirror == Mirror.NONE) return reflected;
        // A reflection reverses handedness; a rotation alone points the side window inward.
        if (this == HeliIrcmRegistry.WINGTIP_LEFT.get()) {
            return HeliIrcmRegistry.WINGTIP_RIGHT.get().defaultBlockState().setValue(FACING, reflected.getValue(FACING));
        }
        if (this == HeliIrcmRegistry.WINGTIP_RIGHT.get()) {
            return HeliIrcmRegistry.WINGTIP_LEFT.get().defaultBlockState().setValue(FACING, reflected.getValue(FACING));
        }
        return reflected;
    }
}
