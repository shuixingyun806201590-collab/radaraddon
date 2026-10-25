package com.verr1.taov.blocks.command_radio;

import com.verr1.taov.blocks.TaovIslandBase;
import com.verr1.taov.blocks.ai_naval.AINavalBlockEntity;
import com.verr1.taov.blocks.cannon_control.big_cannon.AIBigCannonControllerBlockEntity;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.TaovTeamShipdockData;
import com.verr1.taov.foundation.data.TaovTeamShipdockStorage;
import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.index.TaovSoundEvents;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;

public class CommandRadioBlockEntity extends TaovIslandBase {
   public int commandRange = 1000;
   private static final double MIN_HEADING_SPEED = 0.1;

   public CommandRadioBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   public Map<Long, AllyCommandEntry> getAllyPositions() {
      Map<Long, AllyCommandEntry> positions = new HashMap<>();
      TaovTeamShipsData selfInfo = TaovTeamShipsStorage.get(this.level()).get(this.readSelf().ID());
      if (selfInfo == null) {
         return positions;
      } else {
         TaovTeamShipdockData shipdock = TaovTeamShipdockStorage.get(this.level()).getOrCreate(selfInfo.teamId);
         Vector3d pos3d = this.position();
         BlockPos selfPos = new BlockPos((int)pos3d.x, (int)pos3d.y, (int)pos3d.z);

         for (long shipId : shipdock.deployedShipId) {
            Optional<ServerShip> shipOpt = AIServer.MANAGER.getShipOf(shipId);
            if (!shipOpt.isEmpty() && AIServer.MANAGER.isAI(shipId) && !AIServer.MANAGER.isInPool(shipId)) {
               ServerShip ship = shipOpt.get();
               AIBlockNetwork targetNetwork = AIBlockNetwork.get(ship);
               if (targetNetwork != null) {
                  AIVehicleBlackboard data = targetNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                  if (data.hired && data.team.equals(selfInfo.teamId)) {
                     Vector3dc shipPos3d = ship.getTransform().getPositionInWorld();
                     BlockPos shipPos = new BlockPos((int)shipPos3d.x(), (int)shipPos3d.y(), (int)shipPos3d.z());
                     BlockPos pixel = posToPixel(shipPos, selfPos, 150, 150, 150, this.commandRange);
                     positions.put(shipId, new AllyCommandEntry(pixel, data.toVehicleUnit(), headingOf(ship)));
                  }
               }
            }
         }

         return positions;
      }
   }

   public void setAllyManualTarget(long allyId, long targetId) {
      Optional<ServerShip> allyOpt = AIServer.MANAGER.getShipOf(allyId);
      if (!allyOpt.isEmpty()) {
         if (AIServer.MANAGER.isAI(allyId) && !AIServer.MANAGER.isInPool(allyId)) {
            ServerShip ally = allyOpt.get();
            AIBlockNetwork allyNetwork = AIBlockNetwork.get(ally);
            Optional<ServerShip> targetOpt = AIServer.MANAGER.getShipOf(targetId);
            if (!targetOpt.isEmpty()) {
               if (allyNetwork != null) {
                  ServerShip target = targetOpt.get();
                  AIVehicleBlackboard data = allyNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                  data.targetingType = AITargetingTypes.MANUAL;
                  allyNetwork.forEachObject(AIBigCannonControllerBlockEntity.class, cannon -> cannon.getAITarget().setAsShip(target));
                  allyNetwork.forEachObject(AINavalBlockEntity.class, helm -> {
                     helm.commandTargeting(AITargetingTypes.MANUAL);
                     helm.getAwareness().targeter().setTargetShip(target);
                  });
               }

               this.level().m_5594_(null, this.m_58899_(), TaovSoundEvents.DEPLOY_VEHICLE.getMainEvent(), SoundSource.BLOCKS, 4.0F, 1.0F);
            }
         }
      }
   }

   public void setAllyAutoMod(long allyId) {
      Optional<ServerShip> allyOpt = AIServer.MANAGER.getShipOf(allyId);
      if (!allyOpt.isEmpty()) {
         if (AIServer.MANAGER.isAI(allyId) && !AIServer.MANAGER.isInPool(allyId)) {
            ServerShip ally = allyOpt.get();
            AIBlockNetwork allyNetwork = AIBlockNetwork.get(ally);
            if (allyNetwork != null) {
               AIVehicleBlackboard data = allyNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
               data.targetingType = AITargetingTypes.HIRED;
               allyNetwork.forEachObject(AINavalBlockEntity.class, helm -> helm.commandTargeting(AITargetingTypes.HIRED));
            }

            this.level().m_5594_(null, this.m_58899_(), TaovSoundEvents.RADIO_BEEP.getMainEvent(), SoundSource.BLOCKS, 4.0F, 0.9F);
         }
      }
   }

   public void setAllyPatrolPoint(long allyId, BlockPos pixel) {
      Optional<ServerShip> allyOpt = AIServer.MANAGER.getShipOf(allyId);
      if (!allyOpt.isEmpty()) {
         if (AIServer.MANAGER.isAI(allyId) && !AIServer.MANAGER.isInPool(allyId)) {
            ServerShip ally = allyOpt.get();
            AIBlockNetwork allyNetwork = AIBlockNetwork.get(ally);
            if (allyNetwork != null) {
               AIVehicleBlackboard data = allyNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
               data.targetingType = AITargetingTypes.PATROL_POINT;
               Vector3d pos3d = this.position();
               BlockPos selfPos = new BlockPos((int)pos3d.x, (int)pos3d.y, (int)pos3d.z);
               BlockPos worldPos = pixelToPos(pixel, selfPos, 150, 150, 150, this.commandRange);
               Vector3d center = new Vector3d((double)worldPos.m_123341_(), pos3d.y, (double)worldPos.m_123343_());
               allyNetwork.forEachObject(AINavalBlockEntity.class, helm -> helm.commandPatrol(center));
               this.level().m_5594_(null, this.m_58899_(), TaovSoundEvents.RADIO_BEEP.getMainEvent(), SoundSource.BLOCKS, 4.0F, 1.0F);
            }
         }
      }
   }

   public void setArtilleryTarget(long allyId, long targetId) {
      Optional<ServerShip> allyOpt = AIServer.MANAGER.getShipOf(allyId);
      if (!allyOpt.isEmpty()) {
         if (AIServer.MANAGER.isAI(allyId) && !AIServer.MANAGER.isInPool(allyId)) {
            ServerShip ally = allyOpt.get();
            AIBlockNetwork allyNetwork = AIBlockNetwork.get(ally);
            Optional<ServerShip> targetOpt = AIServer.MANAGER.getShipOf(targetId);
            if (!targetOpt.isEmpty()) {
               if (allyNetwork != null) {
                  ServerShip target = targetOpt.get();
                  AIVehicleBlackboard data = allyNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                  data.targetingType = AITargetingTypes.ARTILLERY_SUPPORT;
                  allyNetwork.forEachObject(AIBigCannonControllerBlockEntity.class, cannon -> cannon.getAITarget().setAsShip(target));
                  allyNetwork.forEachObject(AINavalBlockEntity.class, AINavalBlockEntity::setAsArtilleryMode);
               }

               this.level().m_5594_(null, this.m_58899_(), TaovSoundEvents.RADIO_REJECT.getMainEvent(), SoundSource.BLOCKS, 4.0F, 1.3F);
            }
         }
      }
   }

   public void setArtilleryMove(long allyId, BlockPos pixel) {
      Optional<ServerShip> allyOpt = AIServer.MANAGER.getShipOf(allyId);
      if (!allyOpt.isEmpty()) {
         if (AIServer.MANAGER.isAI(allyId) && !AIServer.MANAGER.isInPool(allyId)) {
            ServerShip ally = allyOpt.get();
            AIBlockNetwork allyNetwork = AIBlockNetwork.get(ally);
            if (allyNetwork != null) {
               AIVehicleBlackboard data = allyNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
               data.targetingType = AITargetingTypes.ARTILLERY_SUPPORT;
               Vector3d pos3d = this.position();
               BlockPos selfPos = new BlockPos((int)pos3d.x, (int)pos3d.y, (int)pos3d.z);
               BlockPos worldPos = pixelToPos(pixel, selfPos, 150, 150, 150, this.commandRange);
               Vector3d point = new Vector3d((double)worldPos.m_123341_(), pos3d.y, (double)worldPos.m_123343_());
               allyNetwork.forEachObject(AINavalBlockEntity.class, helm -> helm.commandArtilleryMoveTo(point));
               this.level().m_5594_(null, this.m_58899_(), TaovSoundEvents.RADIO_BEEP.getMainEvent(), SoundSource.BLOCKS, 4.0F, 1.4F);
            }
         }
      }
   }

   public void setAllyMoveToPoint(long allyId, BlockPos pixel) {
      Optional<ServerShip> allyOpt = AIServer.MANAGER.getShipOf(allyId);
      if (!allyOpt.isEmpty()) {
         if (AIServer.MANAGER.isAI(allyId) && !AIServer.MANAGER.isInPool(allyId)) {
            ServerShip ally = allyOpt.get();
            AIBlockNetwork allyNetwork = AIBlockNetwork.get(ally);
            if (allyNetwork != null) {
               AIVehicleBlackboard data = allyNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
               data.targetingType = AITargetingTypes.MOVE_TO_POINT;
               Vector3d pos3d = this.position();
               BlockPos selfPos = new BlockPos((int)pos3d.x, (int)pos3d.y, (int)pos3d.z);
               BlockPos worldPos = pixelToPos(pixel, selfPos, 150, 150, 150, this.commandRange);
               Vector3d point = new Vector3d((double)worldPos.m_123341_(), pos3d.y, (double)worldPos.m_123343_());
               allyNetwork.forEachObject(AINavalBlockEntity.class, helm -> helm.commandMoveTo(point));
               this.level().m_5594_(null, this.m_58899_(), TaovSoundEvents.RADIO_BEEP.getMainEvent(), SoundSource.BLOCKS, 4.0F, 1.25F);
            }
         }
      }
   }

   public void setAllyFollow(long allyId, int slot) {
      ServerShip self = (ServerShip)this.getShipOn();
      if (self != null) {
         Optional<ServerShip> allyOpt = AIServer.MANAGER.getShipOf(allyId);
         if (!allyOpt.isEmpty()) {
            if (AIServer.MANAGER.isAI(allyId) && !AIServer.MANAGER.isInPool(allyId)) {
               ServerShip ally = allyOpt.get();
               AIBlockNetwork allyNetwork = AIBlockNetwork.get(ally);
               if (allyNetwork != null) {
                  AIVehicleBlackboard data = allyNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                  data.targetingType = AITargetingTypes.FOLLOW;
                  allyNetwork.forEachObject(AINavalBlockEntity.class, helm -> helm.commandFollow(self, slot));
                  this.level().m_5594_(null, this.m_58899_(), TaovSoundEvents.RADIO_BEEP.getMainEvent(), SoundSource.BLOCKS, 4.0F, 1.1F);
               }
            }
         }
      }
   }

   public void setAllyStop(long allyId) {
      Optional<ServerShip> allyOpt = AIServer.MANAGER.getShipOf(allyId);
      if (!allyOpt.isEmpty()) {
         if (AIServer.MANAGER.isAI(allyId) && !AIServer.MANAGER.isInPool(allyId)) {
            ServerShip ally = allyOpt.get();
            AIBlockNetwork allyNetwork = AIBlockNetwork.get(ally);
            if (allyNetwork != null) {
               AIVehicleBlackboard data = allyNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
               if (data.targetingType != AITargetingTypes.ARTILLERY_SUPPORT) {
                  data.targetingType = AITargetingTypes.STOP;
               }

               allyNetwork.forEachObject(AINavalBlockEntity.class, AINavalBlockEntity::commandStop);
               this.level().m_5594_(null, this.m_58899_(), TaovSoundEvents.RADIO_BEEP.getMainEvent(), SoundSource.BLOCKS, 4.0F, 0.7F);
            }
         }
      }
   }

   public void openScreen(ServerPlayer player, BlockPos pos) {
      if (!this.isOnShip()) {
         player.m_213846_(Component.m_237115_("message.taov_core.deploy_radio.fail.not_on_ship"));
      } else if (this.readSelf().mass() < 800000.0) {
         player.m_213846_(Component.m_237110_("message.taov_core.deploy_radio.fail.too_light", new Object[]{800}));
      } else {
         TaovTeamShipsData selfData = TaovTeamShipsStorage.get(this.level()).get(this.readSelf().ID());
         if (selfData == null) {
            player.m_213846_(Component.m_237115_("message.taov_core.deploy_radio.fail.not_registered"));
         } else {
            Map<Long, EnemyCommandEntry> enemyPos = this.collectEnemiesAround();
            Map<Long, AllyCommandEntry> allyPos = this.getAllyPositions();
            Vector3d pos3d = this.position();
            BlockPos worldCenter = new BlockPos((int)pos3d.x, (int)pos3d.y, (int)pos3d.z);
            TaovNetworks.openCommandRadioTo(player, pos, worldCenter, enemyPos, allyPos);
         }
      }
   }

   public Map<Long, EnemyCommandEntry> collectEnemiesAround() {
      Vector3d pos3d = this.position();
      Vec3 pos = new Vec3(pos3d.x(), pos3d.y(), pos3d.z());
      BlockPos selfPos = new BlockPos((int)pos3d.x, (int)pos3d.y, (int)pos3d.z);
      List<ServerShip> enemies = TaovAISpawningUtils.getAIShipsAround(this.level(), pos, (double)this.commandRange);
      Map<Long, EnemyCommandEntry> posList = new HashMap<>();

      for (ServerShip ship : enemies) {
         Vector3dc shipPos3d = ship.getTransform().getPositionInWorld();
         BlockPos shipPos = new BlockPos((int)shipPos3d.x(), (int)shipPos3d.y(), (int)shipPos3d.z());
         BlockPos pixel = posToPixel(shipPos, selfPos, 150, 150, 150, this.commandRange);
         posList.put(ship.getId(), new EnemyCommandEntry(pixel, headingOf(ship)));
      }

      return posList;
   }

   public static float headingOf(ServerShip ship) {
      Vector3dc vel = ship.getVelocity();
      double vx = vel.x();
      double vz = vel.z();
      return vx * vx + vz * vz < 0.010000000000000002 ? 0.0F : (float)Math.toDegrees(Math.atan2(vx, -vz));
   }

   public static BlockPos posToPixel(BlockPos target, BlockPos selfPos, int centerW, int centerH, int screenSize, int maxCoord) {
      int dx = target.m_123341_() - selfPos.m_123341_();
      int dz = target.m_123343_() - selfPos.m_123343_();
      int offsetX = (int)Math.round((double)dx * (double)screenSize / (double)maxCoord);
      int offsetZ = (int)Math.round((double)dz * (double)screenSize / (double)maxCoord);
      int pixelX = Math.max(centerW - screenSize, Math.min(centerW + screenSize - 1, centerW + offsetX));
      int pixelY = Math.max(centerH - screenSize, Math.min(centerH + screenSize - 1, centerH + offsetZ));
      return new BlockPos(pixelX, pixelY, 0);
   }

   public static BlockPos pixelToPos(BlockPos pixel, BlockPos selfPos, int centerW, int centerH, int screenSize, int maxCoord) {
      int offsetX = pixel.m_123341_() - centerW;
      int offsetZ = pixel.m_123342_() - centerH;
      int worldX = selfPos.m_123341_() + (int)Math.round((double)offsetX * (double)maxCoord / (double)screenSize);
      int worldZ = selfPos.m_123343_() + (int)Math.round((double)offsetZ * (double)maxCoord / (double)screenSize);
      return new BlockPos(worldX, selfPos.m_123342_(), worldZ);
   }

   @Override
   public void initializeServer() {
      super.initializeServer();
   }

   @Override
   public void tickServer() {
      super.tickServer();
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
   }

   @Override
   public void scheduledTickServer(long time, int timeGap) {
      super.scheduledTickServer(time, timeGap);
   }
}
