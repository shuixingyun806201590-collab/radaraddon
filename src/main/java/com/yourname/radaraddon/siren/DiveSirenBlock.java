package com.yourname.radaraddon.siren;

import com.yourname.radaraddon.network.SafeClientDispatch;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

public final class DiveSirenBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final DirectionProperty HORIZONTAL_FACING = DirectionProperty.create("horizontal_facing", Direction.Plane.HORIZONTAL);
    public static final EnumProperty<DiveSirenStyle> STYLE = EnumProperty.create("style", DiveSirenStyle.class);

    DiveSirenBlock() {
        super(Properties.of().mapColor(MapColor.METAL).strength(2, 4).sound(SoundType.METAL).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP)
                .setValue(HORIZONTAL_FACING, Direction.NORTH).setValue(STYLE, DiveSirenStyle.COMPACT_FAIRING));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HORIZONTAL_FACING, STYLE);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = ctx.getClickedFace();
        return defaultBlockState().setValue(FACING, face)
                .setValue(HORIZONTAL_FACING, face.getAxis().isVertical() ? ctx.getHorizontalDirection().getOpposite() : face);
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)))
                .setValue(HORIZONTAL_FACING, rotation.rotate(state.getValue(HORIZONTAL_FACING)));
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
                .setValue(HORIZONTAL_FACING, mirror.mirror(state.getValue(HORIZONTAL_FACING)));
    }

    // Collision follows the body and mount. The swept blade disc does not snag a passing player.
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        var face = state.getValue(FACING);
        var axis = state.getValue(HORIZONTAL_FACING);
        boolean pod = state.getValue(STYLE) == DiveSirenStyle.WING_POD;
        double y = pod ? 8 - 3.9 * face.getStepY() : 8;
        double r = pod ? 1.7 : 2.4;
        var shape = box(axis, 8 - r, y - r, 0, 8 + r, y + r, 16);
        if (!pod) shape = Shapes.or(shape, box(axis, 4.5, 4.5, 15, 11.5, 11.5, 16));
        if (face.getAxis().isVertical()) {
            shape = Shapes.or(shape, box(axis, 6.65, face == Direction.UP ? 0 : y, pod ? 6 : 10,
                    9.35, face == Direction.UP ? y : 16, pod ? 11 : 15));
        }
        return shape;
    }

    private static VoxelShape box(Direction axis, double x0, double y0, double z0, double x1, double y1, double z1) {
        if (axis == Direction.EAST || axis == Direction.SOUTH) {
            double end = 16 - z0;
            z0 = 16 - z1;
            z1 = end;
        }
        return axis.getAxis() == Direction.Axis.X ? box(z0, y0, x0, z1, y1, x1) : box(x0, y0, z0, x1, y1, z1);
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DiveSirenBlockEntity(pos, state);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, DiveSirenRegistry.BLOCK_ENTITY.get(), DiveSirenBlockEntity::tick);
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide && hand == InteractionHand.MAIN_HAND)
            SafeClientDispatch.run("com.yourname.radaraddon.siren.client.DiveSirenScreen", "open", BlockPos.class, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("dive_siren.hint").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
