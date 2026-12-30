package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.block.SensorDisplayWrench;
import com.yourname.radaraddon.testflight.craft.DriveByWireSeatCompat;
import com.yourname.radaraddon.testflight.craft.SeatWireBlockEntity;
import com.yourname.radaraddon.testflight.craft.SeatWireServer;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Only the pilot seat is a wire source. The gunner uses the original seat class. */
public final class FlightWireSeatBlock extends SeatblockBlock implements EntityBlock {
    @Override public SeatWireBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SeatWireBlockEntity(pos,state);
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        if (player != null && DriveByWireSeatCompat.loaded()) {
            var stack=player.getItemInHand(hand);
            if (DriveByWireSeatCompat.tool(stack) || (hand==InteractionHand.OFF_HAND
                    && DriveByWireSeatCompat.tool(player.getMainHandItem()))) return InteractionResult.PASS;
            if (SensorDisplayWrench.isWrench(stack)) {
                if (player instanceof ServerPlayer pilot && VsPhysics.isLiveLevel(level)
                        && level.getBlockEntity(pos) instanceof SeatWireBlockEntity seat)
                    SeatWireServer.open(pilot,seat);
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (hand==InteractionHand.MAIN_HAND && stack.isEmpty()
                    && (DriveByWireSeatCompat.tool(player.getOffhandItem())
                    || SensorDisplayWrench.isWrench(player.getOffhandItem()))) return InteractionResult.PASS;
        }
        return super.use(state,level,pos,player,hand,hit);
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!next.is(this) && level instanceof ServerLevel server && VsPhysics.isLiveLevel(server)
                && DriveByWireSeatCompat.loaded()) {
            DriveByWireSeatCompat.remove(server,pos);
        }
        super.onRemove(state,level,pos,next,moving);
    }
}
