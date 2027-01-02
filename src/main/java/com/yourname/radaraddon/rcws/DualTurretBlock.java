package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.CannonSupplyItem;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.*;

public final class DualTurretBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 14, 16);

    final boolean quad;

    public DualTurretBlock() { this(false); }

    public DualTurretBlock(boolean quad) {
        super(Properties.of().strength(4, 8).sound(SoundType.METAL).noOcclusion());
        this.quad = quad;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
    }
    @Override public BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override public BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override public boolean canConnectRedstone(BlockState s, BlockGetter w, BlockPos p, Direction d) { return true; }
    @Override public VoxelShape getShape(BlockState s, BlockGetter w, BlockPos p, CollisionContext c) { return SHAPE; }
    @Override public RenderShape getRenderShape(BlockState s) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new DualTurretEntity(p, s); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level w, BlockState s, BlockEntityType<T> type) {
        return createTickerHelper(type, quad ? RadarAddonMod.QUAD_TURRET_BE.get() : RadarAddonMod.DUAL_TURRET_BE.get(), DualTurretEntity::tick);
    }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        var stack = player.getItemInHand(hand);
        boolean unload = hand == InteractionHand.MAIN_HAND && stack.isEmpty() && player.isShiftKeyDown();
        if (!unload && !(stack.getItem() instanceof CannonSupplyItem)) return InteractionResult.PASS;
        if (!level.isClientSide && VsPhysics.isLiveLevel(level) && level.getBlockEntity(pos) instanceof DualTurretEntity be) {
            if (unload) be.unload(player);
            else be.refill(player, stack);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void onRemove(BlockState s, Level level, BlockPos p, BlockState next, boolean moving) {
        if (!next.is(s.getBlock()) && !moving && !level.isClientSide && level.getBlockEntity(p) instanceof DualTurretEntity be)
            be.dropContents();
        super.onRemove(s, level, p, next, moving);
    }
    @Override public net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(
            net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.BlockGetter world,
            net.minecraft.core.BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext context) {
        return com.yourname.radaraddon.turret.TurretFrames.live(world,pos)
                ? net.minecraft.world.phys.shapes.Shapes.empty() : super.getCollisionShape(state,world,pos,context);
    }
}
