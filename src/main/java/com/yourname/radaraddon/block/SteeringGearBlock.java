package com.yourname.radaraddon.block;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.SteeringGearBlockEntity;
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
 * 舵机：对着舵轮按住右键推拉（见 {@code BridgeControlDragClient}），
 * 持续写入本舰 TAOV {@code player_helm} pivot。比较器输出 = 舵角编码 0..14（7=正舵）。
 */
public class SteeringGearBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** 0..14 → 舵角 -7..+7 */
    public static final IntegerProperty ANGLE = IntegerProperty.create("angle", 0, SteeringGearBlockEntity.MAX_STEP * 2);

    /** 实体碰撞：底座柱体 */
    private static final VoxelShape COLLISION = Block.box(2, 0, 2, 14, 16, 14);

    /**
     * 互动/描边（按 NORTH：模型 -Z 为舵轮朝向）。
     * 辐条/把手约到 ±11 模型单位、前方突出约 7，再放宽一圈方便摸到。
     */
    private static final VoxelShape INTERACT_N = Block.box(-12, 0, -16, 28, 32, 18);
    private static final VoxelShape INTERACT_E = rotateY90(INTERACT_N);
    private static final VoxelShape INTERACT_S = rotateY90(INTERACT_E);
    private static final VoxelShape INTERACT_W = rotateY90(INTERACT_S);

    public SteeringGearBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(ANGLE, SteeringGearBlockEntity.MAX_STEP));
    }

    /** 俯视顺时针 90°（与 Geo 方块朝向一致） */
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
        builder.add(FACING, ANGLE);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(ANGLE, SteeringGearBlockEntity.MAX_STEP);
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
        return new SteeringGearBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, RadarAddonMod.STEERING_GEAR_ENTITY.get(), SteeringGearBlockEntity::tick);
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
        return Math.min(15, state.getValue(ANGLE));
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                BlockPos neighborPos, boolean isMoving) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, isMoving);
        if (level.isClientSide) return;
        Direction facing = state.getValue(FACING);
        int power = level.getSignal(pos.relative(facing.getOpposite()), facing.getOpposite());
        if (power <= 0) return;
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof SteeringGearBlockEntity gear) {
            int encoded = Math.min(14, power);
            gear.setAngleStep(encoded - SteeringGearBlockEntity.MAX_STEP);
        }
    }
}
