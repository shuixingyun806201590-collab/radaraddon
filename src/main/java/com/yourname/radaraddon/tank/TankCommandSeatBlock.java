package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.crew.CrewMember;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.crew.CrewSeats;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

public final class TankCommandSeatBlock extends TankStationBlock {
    public static final BooleanProperty POWERED=BlockStateProperties.POWERED;
    public TankCommandSeatBlock() {
        super(Properties.of().strength(3f,9f).lightLevel(s->s.getValue(POWERED)?3:0),Block.box(1,0,1,15,12,15));
        registerDefaultState(defaultBlockState().setValue(POWERED,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(POWERED);
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) {
        return new TankSeatBlockEntity(pos,state);
    }

    @Override public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel sl) CrewSeats.seatDestroyed(sl, pos, "broken");
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
        if (level instanceof ServerLevel sl) CrewSeats.seatDestroyed(sl, pos, "explosion");
        super.onBlockExploded(state, level, pos, explosion);
    }

    @Override @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        if (!state.is(now.getBlock()) && level instanceof ServerLevel sl) {
            if (moving) CrewSeats.seatCarriedAway(sl, pos);
            else CrewSeats.seatLeftCell(sl, pos);
        }
        super.onRemove(state, level, pos, now, moving);
    }

    @Override public InteractionResult use(BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) {
        if (hand!=InteractionHand.MAIN_HAND || player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            CrewSeatEntity crewSeat = CrewSeats.seatEntityAt(sl, pos);
            Entity occupant = crewSeat == null || crewSeat.getPassengers().isEmpty() ? null : crewSeat.getPassengers().get(0);
            if (occupant != null) {
                if (occupant instanceof CrewMember m && sp.getUUID().equals(m.owner())) {
                    if (!CrewSeats.standOne(sl, crewSeat, m)) {
                        sp.displayClientMessage(Component.translatable("crew.radaraddon.no_spot", m.getDisplayName()), true);
                        return InteractionResult.CONSUME;
                    }
                } else {
                    sp.displayClientMessage(Component.translatable("crew.radaraddon.seat_taken"), true);
                    return InteractionResult.CONSUME;
                }
            }
            TankSeatSessions.sit(sl,pos,sp);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
