package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * CREW-P1: the three crew seats ({@code crew_seat_driver / _gunner / _commander}), one class, the role is a constructor argument
 * (it starts to matter in P2). Has a block entity (seat id + reservation), no ticker.
 * <p>
 * Death of the rider (card 3.3): NOT in {@code onRemove} - VS clears the source cell with isMoving=false when it assembles a
 * ship, indistinguishable from a removal (lessons/multiblock-cube-moves.md). Fast path only where VS / Create never go: a player
 * breaking it ({@link #playerWillDestroy}) and an explosion ({@link #onBlockExploded}). Everything else (weapons that set air,
 * deleted ships) is caught by the seat entity's own check. A Create contraption carrying the seat away (isMoving=true) puts
 * the rider down without killing it. Top-level.
 */
public class CrewSeatBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 8, 14);

    private final int role;

    public CrewSeatBlock(int role) {
        // dynamicShape: the shape depends on whether an active turret carries the seat (turret_live tag, TK-022; user 11-18)
        super(Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion().dynamicShape());
        this.role = role;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(com.yourname.radaraddon.turret.TurretRegistry.CARRIED, false));
    }

    /** {@link CrewSeatAssign#ROLE_DRIVER} etc. */
    public int role() {
        return role;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, com.yourname.radaraddon.turret.TurretRegistry.CARRIED);   // CARRIED (added 11-18, default false): drawn by the turret's stand-in
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CrewSeatBlockEntity(pos, state);
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel sl) CrewSeats.seatDestroyed(sl, pos, "broken");
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
        if (level instanceof ServerLevel sl) CrewSeats.seatDestroyed(sl, pos, "explosion");
        super.onBlockExploded(state, level, pos, explosion);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        // Create contraption: moving=true. Anything else (VS assembly looks the same as a removal) never kills here: the seat
        // entity probes every tick for where its seat went (code review 1); the interval check alone decides death
        if (!state.is(now.getBlock()) && level instanceof ServerLevel sl) {
            if (moving) CrewSeats.seatCarriedAway(sl, pos);
            else CrewSeats.seatLeftCell(sl, pos);
        }
        super.onRemove(state, level, pos, now, moving);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player == null || player.isShiftKeyDown() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) CrewSeats.playerUse(sl, pos, sp);
        return InteractionResult.CONSUME;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        // user 11-18: on an active turret the seat stays a real block here (turret_live); the turret's stand-in at the turning
        // position takes collision / clicks (TurretLiveInteraction forwards the click here)
        return com.yourname.radaraddon.turret.TurretFrames.live(level, pos) ? net.minecraft.world.phys.shapes.Shapes.empty() : SHAPE;
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
