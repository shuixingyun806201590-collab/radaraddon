package com.yourname.radaraddon.cannon.giant;

import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * ROT-2b power input: a loader cell in one of the 4 rear corners, looking like a casing with a flush shaft port on its rear
 * face (FACING = that face). A Create stress consumer: a shaft (or anything ending in one) in the cell right behind turns
 * the rotor through the 8-tooth pinion on the ring gear (4:1). Formed: drawn by the master.
 */
public class GiantDriveBlock extends HorizontalKineticBlock implements IBE<GiantDriveBlockEntity> {
    public static final BooleanProperty FORMED = GiantCasingBlock.FORMED;

    public GiantDriveBlock(Properties p) {
        super(p);
        BlockState s = defaultBlockState().setValue(FORMED, false);
        for (BooleanProperty b : PipeBlock.PROPERTY_BY_DIRECTION.values()) s = s.setValue(b, false);
        registerDefaultState(s);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(FORMED);
        PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(b::add);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // placed from behind the gun while looking along it: the port faces the player
        BlockState s = defaultBlockState().setValue(HORIZONTAL_FACING, ctx.getHorizontalDirection().getOpposite());
        return GiantCasingBlock.joined(s, ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    public BlockState updateShape(BlockState s, Direction d, BlockState n, LevelAccessor level, BlockPos pos, BlockPos np) {
        return s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), GiantCasingBlock.isLoader(n));
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(HORIZONTAL_FACING);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(HORIZONTAL_FACING).getAxis();
    }

    @Override
    public InteractionResult use(BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (level instanceof ServerLevel sl) GiantForming.report(sl, pos, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(BlockState s, Level level, BlockPos pos, BlockState ns, boolean moving) {
        if (!s.is(ns.getBlock())) GiantForming.removed(level, pos, s, moving);
        super.onRemove(s, level, pos, ns, moving);
    }

    @Override
    public boolean canConnectRedstone(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return state.getValue(FORMED);
    }

    @Override
    public void neighborChanged(BlockState s, Level level, BlockPos pos, Block b, BlockPos from, boolean moving) {
        super.neighborChanged(s, level, pos, b, from, moving);
        if (!(level instanceof ServerLevel server)) return;
        if (!s.getValue(FORMED)) GiantEvents.recoverOnPower(server, pos);
        else if (ExistingBlockEntities.get(level, pos) instanceof GiantDriveBlockEntity be)
            GiantMaster.redstoneDirty(level, be.masterPos());
    }

    @Override
    public Class<GiantDriveBlockEntity> getBlockEntityClass() {
        return GiantDriveBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends GiantDriveBlockEntity> getBlockEntityType() {
        return GiantRegistry.DRIVE_BE.get();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return GiantRegistry.DRIVE_BE.get().create(pos, state);
    }
}
