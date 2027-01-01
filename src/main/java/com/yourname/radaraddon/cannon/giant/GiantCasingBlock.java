package com.yourname.radaraddon.cannon.giant;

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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * ROT-2b loader casing (36 of them make the 3x3x4 loader). Unformed: joins with its neighbours like the ammo box (frame
 * strip only on exposed edges, blockstate multipart); formed: draws nothing, the master (cell (0,0,0)) draws the whole gun.
 * Right-click: why it does not form / what the formed gun is doing.
 */
public class GiantCasingBlock extends Block implements EntityBlock {
    public static final BooleanProperty FORMED = BooleanProperty.create("formed");

    public GiantCasingBlock(Properties p) {
        super(p);
        BlockState s = stateDefinition.any().setValue(FORMED, false);
        for (BooleanProperty b : PipeBlock.PROPERTY_BY_DIRECTION.values()) s = s.setValue(b, false);
        registerDefaultState(s);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FORMED);
        PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(b::add);
    }

    /** Neighbours that are loader cells (casing or power input). */
    public static BlockState joined(BlockState s, BlockGetter level, BlockPos pos) {
        for (Direction d : Direction.values()) s = s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), isLoader(level.getBlockState(pos.relative(d))));
        return s;
    }

    static boolean isLoader(BlockState s) {
        return s.getBlock() instanceof GiantCasingBlock || s.getBlock() instanceof GiantDriveBlock;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return joined(defaultBlockState(), ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    public BlockState updateShape(BlockState s, Direction d, BlockState n, LevelAccessor level, BlockPos pos, BlockPos np) {
        return s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), isLoader(n));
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
        else if (ExistingBlockEntities.get(level, pos) instanceof GiantCasingBlockEntity be)
            GiantMaster.redstoneDirty(level, be.masterPos());
    }

    @Override
    public boolean triggerEvent(BlockState s, Level level, BlockPos pos, int id, int param) {
        BlockEntity be = level.getBlockEntity(pos);
        return be != null && be.triggerEvent(id, param);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState s) {
        return new GiantCasingBlockEntity(pos, s);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState s, BlockEntityType<T> type) {
        if (type != GiantRegistry.CASING_BE.get() || !s.getValue(FORMED)) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<GiantCasingBlockEntity>) GiantMaster::tick;
    }
}
