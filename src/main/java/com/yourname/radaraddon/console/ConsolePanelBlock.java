package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 竖板 / 斜台面板（TK-007 1.1）：FACING 水平四向 = 面法线，朝放置者。
 * 台面见 {@link ConsoleDeskPanelBlock}。面板没有 ticker（TK-007 不变量 1）。
 */
public class ConsolePanelBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape DESK_SHAPE = Block.box(0, 0, 0, 16, 12, 16);

    private final ConsolePanelShape shape;

    public ConsolePanelBlock(ConsolePanelShape shape) {
        super(Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion());
        this.shape = shape;
        registerDefaultState(defaultState(stateDefinition.any()));
    }

    protected BlockState defaultState(BlockState any) {
        return any.setValue(FACING, Direction.NORTH);
    }

    public ConsolePanelShape shape() {
        return shape;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    /** 面法线：竖板/斜台 = FACING，台面 = UP。斜台的 30° 倾角由 {@link #shape()} 表示。 */
    public static Direction normal(BlockState state) {
        if (state.getBlock() instanceof ConsoleDeskPanelBlock) return Direction.UP;
        return state.hasProperty(FACING) ? state.getValue(FACING) : Direction.NORTH;
    }

    /** 面向面板时画面的"上"：竖板/斜台 = UP，台面 = ORIENTATION。 */
    public static Direction up(BlockState state) {
        if (state.getBlock() instanceof ConsoleDeskPanelBlock) {
            return state.getValue(ConsoleDeskPanelBlock.ORIENTATION);
        }
        return Direction.UP;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (!ConsoleBlockRules.mayPlace(ctx, ConsoleNodeKind.PANEL)) return null;
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shape == ConsolePanelShape.DESK ? DESK_SHAPE : Shapes.block();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ConsolePanelBlockEntity(pos, state);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!old.is(state.getBlock())) ConsoleBlockRules.placed(level, pos);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        if (state.is(now.getBlock())) {
            super.onRemove(state, level, pos, now, moving);
            return;
        }
        BlockPos core = null;
        if (level.getBlockEntity(pos) instanceof ConsolePanelBlockEntity panel) core = panel.corePos();
        super.onRemove(state, level, pos, now, moving);
        ConsoleBlockRules.removed(level, pos, core);
    }
}
