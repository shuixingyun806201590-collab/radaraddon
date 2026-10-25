package com.verr1.taov.index;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllTags.AllBlockTags;
import com.simibubi.create.content.contraptions.BlockMovementChecks;
import com.simibubi.create.content.contraptions.ContraptionMovementSetting;
import com.simibubi.create.content.contraptions.BlockMovementChecks.CheckResult;
import com.simibubi.create.content.contraptions.bearing.ClockworkBearingBlock;
import com.simibubi.create.content.contraptions.bearing.ClockworkBearingBlockEntity;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlock;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.contraptions.chassis.AbstractChassisBlock;
import com.simibubi.create.content.contraptions.piston.MechanicalPistonBlock;
import com.simibubi.create.content.contraptions.piston.MechanicalPistonBlock.PistonState;
import com.simibubi.create.content.contraptions.pulley.PulleyBlock;
import com.simibubi.create.content.contraptions.pulley.PulleyBlockEntity;
import com.simibubi.create.content.trains.station.StationBlock;
import com.simibubi.create.content.trains.track.ITrackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;

public class TaovMovementChecks {
   public static void register() {
      BlockMovementChecks.registerMovementAllowedCheck(
         (state, world, pos) -> state.m_204336_(TaovTags.TaovBlockTags.UNMOVEABLE)
               ? CheckResult.of(false)
               : CheckResult.of(originalCreateMovementCheck(state, world, pos))
      );
   }

   private static boolean originalCreateMovementCheck(BlockState state, Level world, BlockPos pos) {
      Block block = state.m_60734_();
      if (block instanceof AbstractChassisBlock) {
         return true;
      } else if (state.m_60800_(world, pos) == -1.0F) {
         return false;
      } else if (AllBlockTags.RELOCATION_NOT_SUPPORTED.matches(state)) {
         return false;
      } else if (AllBlockTags.NON_MOVABLE.matches(state)) {
         return false;
      } else if (ContraptionMovementSetting.get(state.m_60734_()) == ContraptionMovementSetting.UNMOVABLE) {
         return false;
      } else if (block instanceof MechanicalPistonBlock && state.m_61143_(MechanicalPistonBlock.STATE) != PistonState.MOVING) {
         return true;
      } else {
         if (block instanceof MechanicalBearingBlock) {
            BlockEntity be = world.m_7702_(pos);
            if (be instanceof MechanicalBearingBlockEntity) {
               return !((MechanicalBearingBlockEntity)be).isRunning();
            }
         }

         if (block instanceof ClockworkBearingBlock) {
            BlockEntity be = world.m_7702_(pos);
            if (be instanceof ClockworkBearingBlockEntity) {
               return !((ClockworkBearingBlockEntity)be).isRunning();
            }
         }

         if (block instanceof PulleyBlock) {
            BlockEntity be = world.m_7702_(pos);
            if (be instanceof PulleyBlockEntity) {
               return !((PulleyBlockEntity)be).running;
            }
         }

         if (AllBlocks.BELT.has(state)) {
            return true;
         } else if (state.m_60734_() instanceof GrindstoneBlock) {
            return true;
         } else if (state.m_60734_() instanceof ITrackBlock) {
            return false;
         } else {
            return state.m_60734_() instanceof StationBlock ? false : state.m_60811_() != PushReaction.BLOCK;
         }
      }
   }
}
