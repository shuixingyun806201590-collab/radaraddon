package com.yourname.radaraddon.block;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.EngineTelegraphBlockEntity;
import com.yourname.radaraddon.ship.EngineOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.atomic.AtomicReference;

/**
 * 车钟：对着模型按住右键拖动换挡（见 {@code BridgeControlDragClient}），
 * 持续写入本舰 TAOV {@code player_helm} 推力。比较器输出 = 指令序号 0..6。
 */
public class EngineTelegraphBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty ORDER = IntegerProperty.create("order", 0, EngineOrder.values().length - 1);

    private static final VoxelShape COLLISION = Block.box(2, 0, 2, 14, 16, 14);
    /** NORTH：表盘朝 -Z，包住表头/把手（与舵机同级，随 FACING 旋转） */
    private static final VoxelShape INTERACT_N = Block.box(-8, 0, -12, 24, 28, 16);
    private static final VoxelShape INTERACT_E = rotateY90(INTERACT_N);
    private static final VoxelShape INTERACT_S = rotateY90(INTERACT_E);
    private static final VoxelShape INTERACT_W = rotateY90(INTERACT_S);

    public EngineTelegraphBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(ORDER, EngineOrder.STOP.ordinal()));
    }

    private static VoxelShape rotateY90(VoxelShape shape) {
        AtomicReference<VoxelShape> acc = new AtomicReference<>(Shapes.empty());
        shape.forAllBoxes((x1, y1, z1, x2, y2, z2) ->
                acc.set(Shapes.or(acc.get(), Shapes.box(1.0 - z2, y1, x1, 1.0 - z1, y2, x2))));
        return acc.get().optimize();
    }

    private static VoxelShape interactShape(Direction facing) {
        return switch (facing) {
            case SOUTH -> INTERACT_S;
            case WEST -> INTERACT_W;
            case EAST -> INTERACT_E;
            default -> INTERACT_N;
        };
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ORDER);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(ORDER, EngineOrder.STOP.ordinal());
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return interactShape(state.getValue(FACING));
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return COLLISION;
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return COLLISION;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new EngineTelegraphBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, RadarAddonMod.ENGINE_TELEGRAPH_ENTITY.get(), EngineTelegraphBlockEntity::tick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                  InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        return level.isClientSide ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return Math.min(15, state.getValue(ORDER));
    }

    @Override
    public boolean isSignalSource(BlockState state) {
        return false;
    }

    @SuppressWarnings("deprecation")
    @Override
    public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return 0;
    }
}
