package com.yourname.radaraddon.console;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import org.jetbrains.annotations.Nullable;

/**
 * 台面面板（TK-007 1.1）：FACING 固定 UP（面法线），ORIENTATION 水平四向 = 画面"上"（放置者看出去的方向）。
 * 与竖板同一个 BE 类。
 */
public class ConsoleDeskPanelBlock extends ConsolePanelBlock {

    public static final DirectionProperty DESK_FACING = BlockStateProperties.FACING;
    public static final DirectionProperty ORIENTATION =
            DirectionProperty.create("orientation", Direction.Plane.HORIZONTAL);

    public ConsoleDeskPanelBlock() {
        super(ConsolePanelShape.DESK);
    }

    @Override
    protected BlockState defaultState(BlockState any) {
        return any.setValue(DESK_FACING, Direction.UP).setValue(ORIENTATION, Direction.NORTH);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(DESK_FACING, ORIENTATION);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (!ConsoleBlockRules.mayPlace(ctx, ConsoleNodeKind.PANEL)) return null;
        return defaultBlockState().setValue(ORIENTATION, ctx.getHorizontalDirection());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(ORIENTATION, rot.rotate(state.getValue(ORIENTATION)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(ORIENTATION)));
    }
}
