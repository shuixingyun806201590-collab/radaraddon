package com.verr1.taov.blocks.ai_spawner;

import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.type.descriptive.VehiclePositioningMode;
import com.verr1.taov.foundation.type.descriptive.VehicleSpawnMode;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.data.schematic.AISchematic;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.VariableTicker;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

public class AISpawnerBlockEntity extends TaovBlockEntityBase {
   protected final VariableTicker spawningWorker = new VariableTicker(this::scheduleSpawn);
   protected VehicleSpawnMode spawnMode = VehicleSpawnMode.POOL;
   protected VehiclePositioningMode positioningMode = VehiclePositioningMode.RIGID;
   protected String namespace = "default";
   protected String vehicleName = "default";
   protected double availableRange = 360.0;
   protected double spawnRange = 150.0;
   protected double spawnHeight = 68.0;
   protected int spawnDuration = 1200;
   protected int minStrength = 1;
   protected int maxStrength = 1;
   protected boolean activate = false;
   boolean limitAIAmounts = true;
   int maxAICount = 2;
   List<Long> AIs = new ArrayList<>();
   private int initCooldown = (int)(200.0 * Math.random());

   public AISpawnerBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerString(this::getNamespace, this::setNamespace, TaovNetKeys.NAMESPACE);
      this.registerString(this::getVehicleName, this::setVehicleName, TaovNetKeys.VEHICLE_NAME);
      this.registerDouble(this::getAvailableRange, this::setAvailableRange, TaovNetKeys.AVAILABLE_RANGE);
      this.registerDouble(this::getSpawnRange, this::setSpawnRange, TaovNetKeys.SPAWN_RANGE);
      this.registerDouble(this::getSpawnHeight, this::setSpawnHeight, TaovNetKeys.SPAWN_HEIGHT);
      this.registerInt(this::getSpawnDuration, this::setSpawnDuration, TaovNetKeys.SPAWN_DURATION);
      this.registerInt(this::getMinStrength, this::setMinStrength, TaovNetKeys.MIN_STRENGTH);
      this.registerInt(this::getMaxStrength, this::setMaxStrength, TaovNetKeys.MAX_STRENGTH);
      this.registerEnum(this::getSpawnMode, this::setSpawnMode, VehicleSpawnMode.class, TaovNetKeys.SPAWN_MODE);
      this.registerEnum(this::getPositioningMode, this::setPositioningMode, VehiclePositioningMode.class, TaovNetKeys.POSITIONING_MODE);
      this.registerBoolean(this::getActivate, this::setActivate, TaovNetKeys.ACTIVATE);
      this.registerInt(this::maxAICount, this::setMaxAICount, TaovNetKeys.MAX_AI_COUNT);
   }

   public void tickServer() {
      super.tickServer();
      if (this.activate) {
         if (this.initCooldown < 300) {
            this.initCooldown++;
         } else {
            this.spawningWorker.tick();
         }
      }
   }

   protected boolean shouldSpawn(ServerLevel level) {
      if (this.maxAICount < 0) {
         return true;
      } else if (this.AIs.size() >= this.maxAICount) {
         return false;
      } else {
         Vector3d selfPos = this.position();
         List<ServerPlayer> players = level.m_6907_();
         double distSqr = this.availableRange * this.availableRange;

         for (ServerPlayer p : players) {
            Vec3 playerPos = p.m_20182_();
            double dist = selfPos.distanceSquared(playerPos.m_7096_(), playerPos.m_7098_(), playerPos.m_7094_());
            if (dist < distSqr) {
               return true;
            }
         }

         return false;
      }
   }

   public void scheduleSpawn(VariableTicker.TickCallback callback) {
      callback.setCooldownTicks(this.spawnDuration);
      this.AIs.removeIf(ai -> AIServer.MANAGER.isInPool(ai));
      if (this.shouldSpawn(this.level())) {
         AIVehicleBlackboard vehicleInfo = AIVehicleBlackboard.getDefault();
         AIVehicleUnit vehicle;
         if (this.spawnMode == VehicleSpawnMode.FIXED) {
            AISchematic schematic = AIServer.SCHEMATICS_MANAGER.getLoaded(new SchematicKey(this.namespace, this.vehicleName));
            if (schematic == null) {
               TaovMod.LOGGER.info("no such schematic");
               return;
            }

            vehicle = new AIVehicleUnit(this.namespace, this.vehicleName, "default", 1, "default", 1, 1);
         } else {
            String key = this.namespace + ":" + this.vehicleName;
            List<AIVehicleUnit> poolRaw = AIVehicleUnitList.get(key);
            if (poolRaw.isEmpty()) {
               TaovMod.LOGGER.info("wtf you are typing in???");
               return;
            }

            List<AIVehicleUnit> pool = TaovAISpawningUtils.filterVehiclesFromStrength(poolRaw, this.minStrength, this.maxStrength);
            if (pool.isEmpty()) {
               TaovMod.LOGGER.info("pool is empty");
               return;
            }

            vehicle = TaovAISpawningUtils.selectVehicleFromPool(pool);
         }

         if (vehicle == null) {
            TaovMod.LOGGER.info("no such vehicle");
         } else {
            double height = this.spawnHeight;
            Vector3d selfPos = this.position();
            Vec3 spawnPos = TaovAISpawningUtils.findGenerationPoint(new Vec3(selfPos.x(), selfPos.y(), selfPos.z()), height, (int)this.spawnRange);
            if (Objects.equals(vehicle.vehicleType, "taov_core:ship")) {
               int x = 1;

               while (true) {
                  if (x < 4) {
                     BlockPos spawnPosBP = new BlockPos((int)spawnPos.f_82479_, (int)spawnPos.f_82480_, (int)spawnPos.f_82481_);
                     if (!TaovAISpawningUtils.checkInBiome(BiomeTags.f_207603_, spawnPosBP, this.level())
                        && TaovAISpawningUtils.navalAvailable(spawnPosBP, this.level())) {
                        spawnPos = TaovAISpawningUtils.findGenerationPoint(new Vec3(selfPos.x(), selfPos.y(), selfPos.z()), height, (int)this.spawnRange);
                        x++;
                        continue;
                     }
                  }

                  if (!TaovAISpawningUtils.checkInBiome(
                        BiomeTags.f_207603_, new BlockPos((int)spawnPos.f_82479_, (int)spawnPos.f_82480_, (int)spawnPos.f_82481_), this.level()
                     )
                     || !TaovAISpawningUtils.navalAvailable(new BlockPos((int)spawnPos.f_82479_, (int)spawnPos.f_82480_, (int)spawnPos.f_82481_), this.level())
                     )
                   {
                     TaovMod.LOGGER.info("cannot find valid point for spawning");
                     return;
                  }
                  break;
               }
            }

            TaovAISpawningUtils.mergeInfoFromSpawn(vehicle, vehicleInfo);
            if (this.aiNetwork().isPresent()) {
               AIVehicleBlackboard selfBlackboard = this.aiNetwork().get().getAttachedData().get(TaovAISpawningUtils.AI_INFO);
               if (selfBlackboard != null) {
                  TaovAISpawningUtils.mergeInfoFromCarrier(vehicleInfo, selfBlackboard);
               }
            }

            AISpawnResult result = TaovAISpawningUtils.spawnVehicleFromUnit(vehicle, spawnPos, this.level(), vehicleInfo);
            TaovAISpawningUtils.notifyPlayersAround(
               spawnPos, this.level(), (int)this.spawnRange, false, Component.m_237115_("ship." + vehicle.namespace + "." + vehicle.name)
            );
            if (result.status == AISpawnResult.Status.SUCCESS) {
               this.AIs.add(result.id);
            }
         }
      }
   }

   @Override
   public void lazyTickServer() {
   }

   public VehicleSpawnMode getSpawnMode() {
      return this.spawnMode;
   }

   public void setSpawnMode(VehicleSpawnMode mode) {
      this.spawnMode = mode;
   }

   public VehiclePositioningMode getPositioningMode() {
      return this.positioningMode;
   }

   public void setPositioningMode(VehiclePositioningMode mode) {
      this.positioningMode = mode;
   }

   public String getNamespace() {
      return this.namespace;
   }

   public void setNamespace(String namespace) {
      this.namespace = namespace;
   }

   public String getVehicleName() {
      return this.vehicleName;
   }

   public void setVehicleName(String vehicleName) {
      this.vehicleName = vehicleName;
   }

   public double getSpawnRange() {
      return this.spawnRange;
   }

   public void setSpawnRange(double spawnRange) {
      this.spawnRange = spawnRange;
   }

   public double getSpawnHeight() {
      return this.spawnHeight;
   }

   public void setSpawnHeight(double spawnHeight) {
      this.spawnHeight = spawnHeight;
   }

   public int getSpawnDuration() {
      return this.spawnDuration;
   }

   public void setSpawnDuration(int spawnDuration) {
      this.spawnDuration = spawnDuration;
   }

   public int getMinStrength() {
      return this.minStrength;
   }

   public void setMinStrength(int minStrength) {
      this.minStrength = minStrength;
   }

   public int getMaxStrength() {
      return this.maxStrength;
   }

   public void setMaxStrength(int maxStrength) {
      this.maxStrength = maxStrength;
   }

   public double getAvailableRange() {
      return this.availableRange;
   }

   public void setAvailableRange(double availableRange) {
      this.availableRange = availableRange;
   }

   public boolean getActivate() {
      return this.activate;
   }

   public void setActivate(boolean activate) {
      this.activate = activate;
   }

   public int maxAICount() {
      return this.maxAICount;
   }

   public void setMaxAICount(int maxAICount) {
      this.maxAICount = maxAICount;
   }
}
