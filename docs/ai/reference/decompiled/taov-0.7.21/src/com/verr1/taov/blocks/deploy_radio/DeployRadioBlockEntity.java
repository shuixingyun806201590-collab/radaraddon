package com.verr1.taov.blocks.deploy_radio;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.taov.blocks.TaovIslandBase;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamShipdockData;
import com.verr1.taov.foundation.data.TaovTeamShipdockStorage;
import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.index.TaovSoundEvents;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.util.TaovAISpawningUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

public class DeployRadioBlockEntity extends TaovIslandBase {
   public int cooldown = -1;

   public DeployRadioBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   public List<BlockPos> collectEnemiesAround() {
      Vector3d pos3d = this.position();
      Vec3 pos = new Vec3(pos3d.x(), pos3d.y(), pos3d.z());
      BlockPos selfPos = new BlockPos((int)pos3d.x, (int)pos3d.y, (int)pos3d.z);
      List<ServerShip> enemies = TaovAISpawningUtils.getAIShipsAround(this.level(), pos, 500.0);
      List<BlockPos> posList = new ArrayList<>();

      for (ServerShip ship : enemies) {
         Vector3dc shipPos3d = ship.getTransform().getPositionInWorld();
         BlockPos shipPos = new BlockPos((int)shipPos3d.x(), (int)shipPos3d.y(), (int)shipPos3d.z());
         posList.add(posToPixel(shipPos, selfPos, 150, 150, 150, 500));
      }

      return posList;
   }

   public List<AIVehicleUnit> collectVehicleFromTeam() {
      List<AIVehicleUnit> vehicleList = new ArrayList<>();
      if (!this.isOnShip()) {
         return vehicleList;
      } else {
         TaovTeamShipsData selfData = TaovTeamShipsStorage.get(this.level()).get(this.readSelf().ID());
         if (selfData == null) {
            return vehicleList;
         } else {
            TaovTeamShipdockStorage shipdockStorage = TaovTeamShipdockStorage.get(this.level());
            TaovTeamShipdockData shipdockData = shipdockStorage.getOrCreate(selfData.teamId);
            Map<String, AIVehicleUnit> vehicleMap = new HashMap<>();

            for (AIVehicleUnit vehicle : shipdockData.reserved) {
               vehicleMap.put(vehicle.namespace + "." + vehicle.name, vehicle);
            }

            vehicleList.addAll(vehicleMap.values());
            return vehicleList;
         }
      }
   }

   public void deployAlly(AIVehicleUnit deployType, BlockPos pixel, ServerPlayer player) {
      if (this.cooldown > 0) {
         this.level().m_5594_(null, this.m_58899_(), TaovSoundEvents.RADIO_REJECT.getMainEvent(), SoundSource.BLOCKS, 4.0F, 1.0F);
         player.m_213846_(Component.m_237115_("message.taov_core.deploy_radio.fail.cooling"));
      } else {
         TaovTeamShipsData selfData = TaovTeamShipsStorage.get(this.level()).get(this.readSelf().ID());
         if (selfData != null) {
            TaovPlayerStatsData playerData = TaovPlayerStatsStorage.get(this.level()).getOrCreate(selfData.teamId);
            TaovTeamShipdockData shipdock = TaovTeamShipdockStorage.get(this.level()).getOrCreate(selfData.teamId);
            shipdock.deployedShipId.removeIf(id -> !TaovAISpawningUtils.checkShipDeployed(id));
            if (shipdock.deployedShipId.size() >= playerData.maxDeployedAlly) {
               player.m_213846_(Component.m_237110_("message.taov_core.deploy_ally.fail.too_many_ships", new Object[]{playerData.maxDeployedAlly}));
               this.level().m_5594_(null, this.m_58899_(), TaovSoundEvents.RADIO_REJECT.getMainEvent(), SoundSource.BLOCKS, 4.0F, 1.0F);
            } else {
               Vector3d pos3d = this.position();
               BlockPos selfPos = new BlockPos((int)pos3d.x, (int)pos3d.y, (int)pos3d.z);
               BlockPos deployBlockPos = pixelToPos(pixel, selfPos, 150, 150, 150, 500);
               Vec3 deployPos = new Vec3((double)deployBlockPos.m_123341_(), 68.0, (double)deployBlockPos.m_123343_());
               if (TaovAISpawningUtils.checkAllyGeneratePosition(deployPos, player, this.level())) {
                  int pendingTime = selfPos.m_123333_(deployBlockPos) / 2 + 40;
                  player.m_213846_(
                     Component.m_237110_("message.taov_core.deploy_ally.pending", new Object[]{String.format("%.1f", (double)pendingTime / 20.0)})
                  );
                  ControlCraftServer.SERVER_EXECUTOR.executeLater(() -> {
                     AISpawnResult result = TaovAISpawningUtils.generateAlly(deployType, this.level(), selfData.teamId, deployPos, "taov_core:ship", player);
                  }, pendingTime);
                  this.cooldown = pendingTime + 100;
                  this.level().m_5594_(null, this.m_58899_(), TaovSoundEvents.DEPLOY_VEHICLE.getMainEvent(), SoundSource.BLOCKS, 6.0F, 1.0F);
                  TaovAdvancements.HIRE_ALLY.award(player);
               } else {
                  this.level().m_5594_(null, this.m_58899_(), TaovSoundEvents.RADIO_REJECT.getMainEvent(), SoundSource.BLOCKS, 4.0F, 1.0F);
               }
            }
         }
      }
   }

   public void retireAlly(AIVehicleUnit retire, ServerPlayer player) {
      TaovTeamShipsData selfData = TaovTeamShipsStorage.get(this.level()).get(this.readSelf().ID());
      if (selfData != null) {
         TaovTeamShipdockStorage shipdockStorage = TaovTeamShipdockStorage.get(this.level());
         TaovTeamShipdockData shipdock = shipdockStorage.getOrCreate(selfData.teamId);
         AIVehicleUnit toRemove = null;

         for (AIVehicleUnit vehicle : shipdock.reserved) {
            if (vehicle.namespace.equals(retire.namespace) && vehicle.name.equals(retire.name)) {
               toRemove = vehicle;
               break;
            }
         }

         if (toRemove != null) {
            shipdock.reserved.remove(toRemove);
            shipdockStorage.m_77762_();
            player.m_213846_(Component.m_237115_("message.taov_core.deploy_radio.retired"));
         }
      }
   }

   public void openScreen(ServerPlayer player, BlockPos pos) {
      if (!this.isOnShip()) {
         player.m_213846_(Component.m_237115_("message.taov_core.deploy_radio.fail.not_on_ship"));
      } else {
         double maxMass = 800000.0;
         if (this.readSelf().mass() < maxMass) {
            player.m_213846_(Component.m_237110_("message.taov_core.deploy_radio.fail.too_light", new Object[]{String.format("%.0f", maxMass / 1000.0)}));
         } else {
            TaovTeamShipsData selfData = TaovTeamShipsStorage.get(this.level()).get(this.readSelf().ID());
            if (selfData == null) {
               player.m_213846_(Component.m_237115_("message.taov_core.deploy_radio.fail.not_registered"));
            } else {
               Vector3d pos3d = this.position();
               BlockPos worldCenter = new BlockPos((int)pos3d.x, (int)pos3d.y, (int)pos3d.z);
               TaovNetworks.openDeployRadioTo(
                  player, pos, worldCenter, this.collectEnemiesAround(), this.collectVehicleFromTeam(), this.collectVehicleCountFromTeam()
               );
            }
         }
      }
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

   public Map<String, Integer> collectVehicleCountFromTeam() {
      Map<String, Integer> counts = new HashMap<>();
      if (!this.isOnShip()) {
         return counts;
      } else {
         TaovTeamShipsData selfData = TaovTeamShipsStorage.get(this.level()).get(this.readSelf().ID());
         if (selfData == null) {
            return counts;
         } else {
            TaovTeamShipdockData shipdockData = TaovTeamShipdockStorage.get(this.level()).getOrCreate(selfData.teamId);

            for (AIVehicleUnit vehicle : shipdockData.reserved) {
               String key = vehicle.namespace + "." + vehicle.name;
               counts.merge(key, 1, Integer::sum);
            }

            return counts;
         }
      }
   }

   @Override
   public void tickServer() {
      super.tickServer();
      if (this.cooldown > 0) {
         this.cooldown--;
      }
   }

   @Override
   public void lazyTickServer() {
   }
}
