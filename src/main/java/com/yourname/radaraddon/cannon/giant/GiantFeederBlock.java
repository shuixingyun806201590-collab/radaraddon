package com.yourname.radaraddon.cannon.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * ROT-2b feeder: the middle cell of one loader face, layer z 1 (where a retracted shell lies). FACING = outward from the
 * loader (the clicked face), AXIS = the gun axis (set again when the gun forms). Fixed part: always drawn by its own model;
 * the magazine around it pushes the next shell in.
 */
public class GiantFeederBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;

    public GiantFeederBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(AXIS, Direction.Axis.Z));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, AXIS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction out = ctx.getClickedFace();
        Direction.Axis axis = out.getAxis().isHorizontal()
                ? (out.getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X)
                : ctx.getHorizontalDirection().getAxis();
        return defaultBlockState().setValue(FACING, out).setValue(AXIS, axis);
    }

    @Override
    public void onRemove(BlockState s, Level level, BlockPos pos, BlockState ns, boolean moving) {
        if (!s.is(ns.getBlock())) GiantForming.removed(level, pos, s, moving);
        super.onRemove(s, level, pos, ns, moving);
    }
}
