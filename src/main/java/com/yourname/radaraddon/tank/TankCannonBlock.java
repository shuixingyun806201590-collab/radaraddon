package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.cannon.ModernCannonScopeBind;
import com.yourname.radaraddon.cannon.ModernCannonScopeOps;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

public final class TankCannonBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape NS = Block.box(1, 1, 0, 15, 15, 16);
    private static final VoxelShape EW = Block.box(0, 1, 1, 16, 15, 15);
    private final int caliber;

    public TankCannonBlock(int caliber) {
        super(Properties.of().strength(6, 28).sound(SoundType.METAL).noOcclusion().dynamicShape().requiresCorrectToolForDrops());
        this.caliber = TankGunSpec.of(caliber).caliber();
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public int caliber() { return caliber; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }
    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }
    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (TurretFrames.live(level, pos)) return Shapes.empty();
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? NS : EW;
    }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new TankCannonBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, TankContent.GUN_BE.get(), (l,p,s,g) -> g.tickGun());
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        if (ModernCannonScopeBind.isScopeItem(stack)) {
            if (player instanceof ServerPlayer sp) ModernCannonScopeOps.bind(sp, sp.serverLevel(), pos, stack);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        TankAmmoKind kind = TankAmmoKind.of(stack);
        if (kind == null) return InteractionResult.PASS;
        if (!kind.allowed(caliber)) return InteractionResult.FAIL;
        if (!level.isClientSide && ExistingBlockEntities.get(level, pos) instanceof TankCannonBlockEntity gun
                && gun.offer(stack) && !player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && !moving && !level.isClientSide
                && ExistingBlockEntities.get(level, pos) instanceof TankCannonBlockEntity gun) gun.spill();
        super.onRemove(state, level, pos, next, moving);
    }
}
