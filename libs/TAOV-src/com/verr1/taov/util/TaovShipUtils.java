package com.verr1.taov.util;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.BlockStressValues;
import com.simibubi.create.content.kinetics.simpleRelays.ShaftBlock;
import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerKineticPortalBlock;
import com.verr1.taov.blocks.player_helm.PlayerHelmKineticPortalBlock;
import com.verr1.taov.foundation.ship_evaluation.ShipEvaluationEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.spaceeye.vmod.utils.Vector3d;
import net.spaceeye.vmod.utils.vs.TeleportShipWithConnectedKt;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesProvider;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlock;

public class TaovShipUtils {
   public static ShipEvaluationEntry getShipEvaluationData(ServerLevel level, long shipId) {
      ServerShip ship = (ServerShip)VSGameUtilsKt.getShipObjectWorld(level.m_7654_()).getAllShips().getById(shipId);
      ShipEvaluationEntry evaluation = ShipEvaluationEntry.getDefault();
      if (ship == null) {
         return evaluation;
      } else {
         AABBic aabb = ship.getShipAABB();
         if (aabb == null) {
            return evaluation;
         } else {
            evaluation.size = new Vec3((double)(aabb.maxX() - aabb.minX()), (double)(aabb.maxY() - aabb.minY()), (double)(aabb.maxZ() - aabb.minZ()));
            evaluation.totalMass = ship.getInertiaData().getMass();
            int minCX = aabb.minX() >> 4;
            int maxCX = aabb.maxX() >> 4;
            int minCZ = aabb.minZ() >> 4;
            int maxCZ = aabb.maxZ() >> 4;
            int minSY = aabb.minY() >> 4;
            int maxSY = aabb.maxY() >> 4;

            for (int cx = minCX; cx <= maxCX; cx++) {
               for (int cz = minCZ; cz <= maxCZ; cz++) {
                  LevelChunk chunk = level.m_6325_(cx, cz);
                  int blockMinX = Math.max(cx << 4, aabb.minX());
                  int blockMaxX = Math.min((cx << 4) + 15, aabb.maxX());
                  int blockMinZ = Math.max(cz << 4, aabb.minZ());
                  int blockMaxZ = Math.min((cz << 4) + 15, aabb.maxZ());

                  for (int sy = minSY; sy <= maxSY; sy++) {
                     LevelChunkSection section = chunk.m_183278_(chunk.m_151564_(sy << 4));
                     int blockMinY = Math.max(sy << 4, aabb.minY());
                     int blockMaxY = Math.min((sy << 4) + 15, aabb.maxY());

                     for (int x = blockMinX; x <= blockMaxX; x++) {
                        for (int z = blockMinZ; z <= blockMaxZ; z++) {
                           for (int y = blockMinY; y <= blockMaxY; y++) {
                              BlockState state = section.m_62982_(x & 15, y & 15, z & 15);
                              BlockPos pos = new BlockPos(x, y, z);
                              if (state.m_60795_()) {
                                 evaluation.airBlock++;
                              } else if (state.m_60734_() instanceof PlayerCannonControllerKineticPortalBlock pcckp) {
                                 evaluation.firePowerPotential = evaluation.firePowerPotential + BlockStressValues.getImpact(pcckp);
                              } else {
                                 Block var35 = state.m_60734_();
                                 if (var35 instanceof PlayerHelmKineticPortalBlock) {
                                    PlayerHelmKineticPortalBlock phkp = (PlayerHelmKineticPortalBlock)var35;
                                    double impact = BlockStressValues.getImpact(phkp);
                                    if (impact > evaluation.mobility) {
                                       evaluation.mobility = impact;
                                    }
                                 } else if (state.m_60734_() == AllBlocks.BLAZE_BURNER.get()) {
                                    evaluation.shipPower += 64.0;
                                 } else if (state.m_60734_() instanceof ShaftBlock sb) {
                                    evaluation.mechanismPoints++;
                                 } else if (state.m_60734_() == AllBlocks.MECHANICAL_ARM.get()) {
                                    evaluation.mechanismPoints += 80.0;
                                 } else {
                                    if (state.m_60734_() instanceof CannonMountBlock) {
                                       evaluation.cannonMounts++;
                                    }

                                    BlockArmorPropertiesProvider blockArmor = BlockArmorPropertiesHandler.getProperties(state);
                                    double toughness = blockArmor.toughness(level, state, pos, true);
                                    evaluation.totalToughness += toughness;
                                    evaluation.totalBlastResistance = evaluation.totalBlastResistance + (double)state.m_60734_().m_7325_();
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }

            if (evaluation.mobility + evaluation.firePowerPotential > evaluation.shipPower) {
               double rotationSpeedRatio = evaluation.shipPower / (evaluation.mobility + evaluation.firePowerPotential);
               evaluation.mobility *= rotationSpeedRatio;
               evaluation.firePowerPotential *= rotationSpeedRatio;
            }

            return evaluation;
         }
      }
   }

   public static boolean teleportShip(ServerLevel level, long shipId, Vec3 target) {
      ServerShip ship = (ServerShip)VSGameUtilsKt.getShipObjectWorld(level.m_7654_()).getAllShips().getById(shipId);
      if (ship == null) {
         return false;
      } else {
         teleportShip(level, ship, target);
         return true;
      }
   }

   public static void teleportShip(ServerLevel level, ServerShip ship, Vec3 target) {
      TeleportShipWithConnectedKt.teleportShipWithConnected(
         level,
         ship,
         new Vector3d(target.f_82479_, target.f_82480_, target.f_82481_),
         ship.getTransform().getShipToWorldRotation(),
         null,
         ship.getChunkClaimDimension()
      );
   }

   public static boolean isOnShipFastCheck(BlockPos pos) {
      int x = pos.m_123341_();
      int z = pos.m_123343_();
      return (10000000 - x | 10000000 + x | 10000000 - z | 10000000 + z) < 0;
   }

   public static boolean isOnShipFastCheck(Vec3 pos) {
      return isOnShipFastCheck(pos.f_82479_, pos.f_82481_);
   }

   public static boolean isOnShipFastCheck(double x, double z) {
      return Math.abs(x) > 1.0E7 | Math.abs(z) > 1.0E7;
   }
}
