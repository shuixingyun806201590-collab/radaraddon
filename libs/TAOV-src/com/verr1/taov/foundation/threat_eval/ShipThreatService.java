package com.verr1.taov.foundation.threat_eval;

import com.verr1.taov.TaovServer;
import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public final class ShipThreatService {
   private ShipThreatService() {
   }

   public static ShipThreatSnapshot getLatestOrSchedule(ServerShip ship) {
      ShipThreatAttachment attachment = ShipThreatAttachment.getOrCreate(ship);
      if (attachment.isDirty()) {
         TaovServer.SHIP_THREAT_SCAN_SERVICE.requestScan(ship);
      }

      return attachment.snapshot();
   }

   @Nullable
   public static ShipThreatAttachment peekAttachment(ServerShip ship) {
      return ShipThreatAttachment.get(ship);
   }

   public static double computeTargetingBias(ServerShip ship, double offensiveWeight, double resourceWeight, double weaknessWeight) {
      ShipThreatSnapshot snapshot = getLatestOrSchedule(ship);
      double offensive = Math.log1p(snapshot.offensiveScore()) * Math.max(0.0, offensiveWeight);
      double resource = Math.log1p(snapshot.resourceScore()) * Math.max(0.0, resourceWeight);
      double weakness = Math.log1p(snapshot.weaknessScore()) * Math.max(0.0, weaknessWeight);
      return offensive + resource + weakness;
   }

   public static void markDirty(ServerShip ship) {
      ShipThreatAttachment.getOrCreate(ship).markDirty();
   }

   public static boolean requestRefresh(ServerShip ship) {
      ShipThreatAttachment attachment = ShipThreatAttachment.getOrCreate(ship);
      attachment.markDirty();
      return TaovServer.SHIP_THREAT_SCAN_SERVICE.requestScan(ship);
   }

   public static void markDirty(ServerLevel level, BlockPos pos) {
      ServerShip ship = VSGameUtilsKt.getShipManagingPos(level, pos);
      if (ship != null) {
         markDirty(ship);
      }
   }

   public static void onBlockStateChanged(ServerLevel level, BlockPos pos, BlockState newState) {
      ServerShip ship = VSGameUtilsKt.getShipManagingPos(level, pos);
      if (ship != null) {
         ThreatEntry nextEntry = ShipThreatClassifier.classify(newState, pos);
         ShipThreatAttachment attachment = ShipThreatAttachment.get(ship);
         if (attachment == null) {
            if (nextEntry == null) {
               return;
            }

            attachment = ShipThreatAttachment.getOrCreate(ship);
         }

         attachment.replaceAt(pos, nextEntry);
      }
   }

   public static void onExplosionDetonate(ServerLevel level, Collection<BlockPos> affectedBlocks) {
      if (affectedBlocks != null && !affectedBlocks.isEmpty()) {
         for (BlockPos blockPos : affectedBlocks) {
            onBlockStateChanged(level, blockPos, Blocks.f_50016_.m_49966_());
         }
      }
   }

   public static void onPlaced(ServerLevel level, BlockPos pos) {
      onBlockStateChanged(level, pos, level.m_8055_(pos));
   }

   public static void onBroken(ServerLevel level, BlockPos pos, @Nullable BlockState previousState) {
      if (previousState != null && !previousState.m_60795_()) {
         onBlockStateChanged(level, pos, Blocks.f_50016_.m_49966_());
      }
   }
}
