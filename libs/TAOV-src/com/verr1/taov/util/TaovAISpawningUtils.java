package com.verr1.taov.util;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.effects.ShipProtectionEffect;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.foundation.data.TaovTeamShipdockData;
import com.verr1.taov.foundation.data.TaovTeamShipdockStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.battles.BattleType;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.buildings.AirportBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
import com.verr1.taov.index.TaovSoundEvents;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.ai.core.Address;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.shao.shaolib.ShaoLib;
import org.joml.Quaterniond;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class TaovAISpawningUtils {
   public static final TicketType<Long> SHIP_GENERATOR_TICKET = TicketType.m_9462_("taov_core:ship_generator", Long::compareTo);
   public static final TagKey<Biome> IS_OCEAN = TagKey.m_203882_(Registries.f_256952_, new ResourceLocation("taov_core", "is_ocean"));
   public static final TagKey<Structure> AVOIDED_STRUCTURE = TagKey.m_203882_(Registries.f_256944_, new ResourceLocation("taov_core", "avoided_structure"));
   public static final String SHIP = "taov_core:ship";
   public static final String AIRCRAFT = "taov_core:aircraft";
   public static final String BOMBER = "taov_core:bomber";
   public static final String SUPERSHIP = "taov_core:supership";
   public static final Address<AIVehicleBlackboard> AI_INFO = new Address<>("taov_core:ai_info", AIVehicleBlackboard.class);

   public static List<AIVehicleUnit> filterVehiclesFromStrength(List<AIVehicleUnit> pool, int minStrength, int maxStrength) {
      List<AIVehicleUnit> list = new ArrayList<>();
      pool.forEach(v -> {
         if (v.strengthReference >= minStrength && v.strengthReference <= maxStrength) {
            list.add(v);
         }
      });
      return list;
   }

   public static List<AIVehicleUnit> filterVehiclesFromType(List<AIVehicleUnit> pool, String type) {
      List<AIVehicleUnit> list = new ArrayList<>();
      pool.forEach(v -> {
         if (v.vehicleType.equalsIgnoreCase(type)) {
            list.add(v);
         }
      });
      return list;
   }

   public static List<AIVehicleUnit> filterVehiclesFromProfession(List<AIVehicleUnit> pool, String profession) {
      List<AIVehicleUnit> list = new ArrayList<>();
      pool.forEach(v -> {
         if (v.profession.equalsIgnoreCase(profession)) {
            list.add(v);
         }
      });
      return list;
   }

   public static AISpawnResult spawnVehicleFromUnit(AIVehicleUnit vehicle, Vec3 pos, ServerLevel level, AIVehicleBlackboard blackboard) {
      SchematicKey key = new SchematicKey(vehicle.namespace, vehicle.name);
      AISpawnResult result = AIServer.MANAGER.spawn(key, ValkyrienSkies.toJOML(pos), new Quaterniond());
      if (result == AISpawnResult.DELETED || result == AISpawnResult.USE_UP) {
         AIServer.MANAGER.joinPool(new SchematicKey("taov", "blank"), level);
         result = AIServer.MANAGER.spawn(new SchematicKey(vehicle.namespace, vehicle.name), ValkyrienSkies.toJOML(pos), new Quaterniond());
         TaovMod.LOGGER.info("Spawned and Joined");
      }

      Optional<ServerShip> generatedShip = AIServer.MANAGER.getShipOf(result.id);
      if (generatedShip.isPresent()) {
         AIBlockNetwork network = AIBlockNetwork.get(generatedShip.get());
         if (network != null) {
            network.getAttachedData().set(AI_INFO, blackboard);
            result.status = AISpawnResult.Status.SUCCESS;
         }
      }

      double mass = AIServer.MANAGER.getShipOf(result.id).map(s -> s.getInertiaData().getMass()).orElse(-1.0);
      TaovMod.LOGGER.info("spawn {} with mass: {}", key, mass);
      return result;
   }

   public static void spawnToLoadChunk(ServerLevel level, int num) {
      int allAis = AIServer.MANAGER.listAllAI().size();
      if (num - allAis > 0) {
         int availableAis = AIServer.MANAGER.listAvailableAI().size();
         int toSpawn = num - allAis + availableAis;
         if (toSpawn > 0) {
            AIVehicleUnit vehicle = AIVehicleUnit.getDefault();
            vehicle.namespace = "taov";
            vehicle.name = "loader";
            Vec3 pos = new Vec3(0.0, -64.0, 0.0);

            for (int i = 0; i < toSpawn; i++) {
               spawnVehicleFromUnit(vehicle, pos, level);
            }
         }
      }
   }

   public static AISpawnResult spawnVehicleFromUnit(AIVehicleUnit vehicle, Vec3 pos, ServerLevel level) {
      return spawnVehicleFromUnit(vehicle, pos, level, AIVehicleBlackboard.getDefault());
   }

   public static AISpawnResult spawnVehicleFromBlackboard(AIVehicleBlackboard blackboard, Vec3 pos, ServerLevel level) {
      return spawnVehicleFromUnit(blackboard.toVehicleUnit(), pos, level, blackboard);
   }

   public static AIVehicleUnit selectVehicleFromPool(List<AIVehicleUnit> src) {
      if (src != null && !src.isEmpty()) {
         ArrayList<AIVehicleUnit> pool = new ArrayList<>(src);
         ThreadLocalRandom rnd = ThreadLocalRandom.current();
         int total = 0;

         for (AIVehicleUnit o : pool) {
            total += Math.max(1, o.weight);
         }

         int r = rnd.nextInt(total);
         int acc = 0;
         int idx = -1;

         for (int i = 0; i < pool.size(); i++) {
            acc += Math.max(1, pool.get(i).weight);
            if (r < acc) {
               idx = i;
               break;
            }
         }

         return pool.get(idx);
      } else {
         return AIVehicleUnit.getDefault();
      }
   }

   public static int[] getStrengthRange(TaovPlayerStatsData playerData, TaovWorldStatsData worldData, Difficulty difficulty) {
      int[] range = new int[2];
      double playerLevel = (double)playerData.playerLevel;
      if (playerData.playerLevel == 0) {
         return range;
      } else {
         double difficultyMultiplier = 1.0;

         difficultyMultiplier = switch (difficulty) {
            case EASY -> 0.85;
            case NORMAL -> 1.0;
            case HARD -> 1.15;
            default -> 1.0;
         };
         WorldPeriodicalProperties worldProperties = worldData.worldPeriodicalProperties;
         double strengthMultiplier = 1.0;
         if (worldProperties.worldTension > 1.0) {
            strengthMultiplier = worldProperties.worldTension;
         }

         range[0] = (int)((playerLevel - 1.0) * 14.0 * strengthMultiplier * difficultyMultiplier) + 5;
         range[1] = (int)(playerLevel * 25.0 * strengthMultiplier * difficultyMultiplier) + 16;
         if (playerData.isMetropolitan) {
            range[0] = (int)(1.8 * (double)range[0]);
            range[1] = (int)(1.3 * (double)range[1]);
         }

         return range;
      }
   }

   public static void notifyPlayersAround(Vec3 pos, ServerLevel level, int distance, boolean shouldAlarm, Component vehicleName) {
      AABB box = AABB.m_165882_(pos, (double)distance, (double)distance / 2.0, (double)distance);

      for (ServerPlayer sp : level.m_45976_(ServerPlayer.class, box)) {
         sp.m_240418_(Component.m_237110_("taov_core.message.ship_generate_player", new Object[]{vehicleName}), true);
         if (shouldAlarm) {
            Holder<SoundEvent> holder = BuiltInRegistries.f_256894_.m_263177_(TaovSoundEvents.SUPERSHIP_ALARM.getMainEvent());
            Vec3 p = sp.m_20182_();
            sp.f_8906_
               .m_9829_(
                  new ClientboundSoundPacket(holder, SoundSource.PLAYERS, p.f_82479_, p.f_82480_, p.f_82481_, 1.0F, 1.0F, RandomSource.m_216327_().m_188505_())
               );
         }
      }
   }

   public static void notifyPlayersAroundCustomize(Vec3 pos, ServerLevel level, int distance, Component message) {
      AABB box = AABB.m_165882_(pos, (double)distance, (double)distance / 2.0, (double)distance);

      for (ServerPlayer sp : level.m_45976_(ServerPlayer.class, box)) {
         sp.m_5661_(message, true);
      }
   }

   public static Vec3 findGenerationPoint(Vec3 playerPos, double height, int dist) {
      double theta = Math.random() * Math.PI * 2.0;
      return new Vec3(playerPos.f_82479_ + (double)dist * Math.cos(theta), height + 3.0, playerPos.f_82481_ + (double)dist * Math.sin(theta));
   }

   public static boolean isProtected(ServerPlayer player) {
      for (MobEffectInstance eff : player.m_21220_()) {
         if (eff.m_19544_() instanceof ShipProtectionEffect) {
            return true;
         }
      }

      return false;
   }

   public static boolean isInSafeSpot(ServerLevel level, BlockPos pos, TaovSafeSpotStorage storage, boolean ignoreSafeSpot) {
      if (ignoreSafeSpot) {
         return false;
      } else {
         ObjectIterator var4 = storage.getMap().long2ObjectEntrySet().iterator();

         while (var4.hasNext()) {
            Entry<TaovSafeSpotData> e = (Entry<TaovSafeSpotData>)var4.next();
            if (TaovIslandUtils.distanceBetween(BlockPos.m_122022_(e.getLongKey()), pos) < ((TaovSafeSpotData)e.getValue()).range) {
               AABB box = AABB.m_165882_(new Vec3((double)pos.m_123341_(), (double)pos.m_123342_(), (double)pos.m_123343_()), 400.0, 150.0, 400.0);

               for (ServerPlayer sp : level.m_45976_(ServerPlayer.class, box)) {
                  sp.m_5661_(Component.m_237115_("taov_core.message.ship_generate_in_safespot"), true);
               }

               return true;
            }
         }

         return false;
      }
   }

   public static boolean checkInBiome(TagKey<Biome> available_biomes, BlockPos spawnBlockPos, ServerLevel level) {
      Holder<Biome> biome = level.m_204166_(spawnBlockPos);
      return biome.m_203656_(available_biomes);
   }

   public static boolean sampleDepth(BlockPos center, int thresh, int radius, int spacing, Function<BlockPos, Integer> depthGetter) {
      int count = radius / spacing;

      for (int i = 0; i < count; i++) {
         double x = (double)(-radius + i * spacing);

         for (int j = 0; j < count; j++) {
            double y = (double)(-radius + j * spacing);
            if (depthGetter.apply(center.m_7918_((int)x, 0, (int)y)) <= thresh) {
               return false;
            }
         }
      }

      return true;
   }

   public static boolean isPointSolid(BlockPos center, int count, int gap, ServerLevel level) {
      int x0 = center.m_123341_();
      int y0 = center.m_123342_();
      int z0 = center.m_123343_();

      for (int i = 0; i < count; i++) {
         int x = x0 + i * gap;

         for (int j = 0; j < count; j++) {
            int z = z0 + j * gap;
            BlockPos point = new BlockPos(x, y0, z);
            if (!level.m_8055_(point).m_60795_() && level.m_6425_(point).m_76178_()) {
               return true;
            }
         }
      }

      return false;
   }

   public static boolean sampleAir(BlockPos center, int radius, int spacing, Function<BlockPos, Boolean> airGetter) {
      int count = radius / spacing;

      for (int i = 0; i < count; i++) {
         double x = MathUtils.lerp((double)i / (double)count, -1.0, 1.0) * (double)spacing;

         for (int j = 0; j < count; j++) {
            double y = MathUtils.lerp((double)j / (double)count, -1.0, 1.0) * (double)spacing;

            for (int l = 0; l < count; l++) {
               double z = MathUtils.lerp((double)l / (double)count, -1.0, 1.0) * (double)spacing;
               if (!airGetter.apply(center.m_7918_((int)x, (int)y, (int)z))) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   public static boolean airAvailable(BlockPos spawnBlockPos, ServerLevel level) {
      IWorld world = IWorld.ofActualOrCached(level, ShaoLib.WORKER);
      Function<BlockPos, Boolean> airGetter = bp -> world.getBlockState(bp).m_60795_();
      return sampleAir(spawnBlockPos, 10, 2, airGetter);
   }

   public static boolean navalAvailable(BlockPos spawnBlockPos, ServerLevel level) {
      IWorld world = IWorld.ofActual(level);
      Function<BlockPos, Integer> depthGetter = bp -> world.getDepth(bp.m_123341_(), bp.m_123343_());
      return sampleDepth(spawnBlockPos, 4, 24, 8, depthGetter);
   }

   public static boolean isInAvoidedStructure(ServerLevel level, BlockPos pos, TagKey<Structure> AVOIDED_STRUCTURE) {
      StructureStart start = level.m_215010_().m_220491_(pos, AVOIDED_STRUCTURE);
      return start != StructureStart.f_73561_ && start.m_73603_();
   }

   public static int getAIShipsAroundCount(ServerLevel level, Vec3 playerPos) {
      return VSGameUtilsKt.getAllShips(level).stream().filter(ship -> {
         if (!AIServer.MANAGER.isAI(ship.getId())) {
            return false;
         } else if (AIServer.MANAGER.isInPool(ship.getId())) {
            return false;
         } else {
            AIBlockNetwork network = AIBlockNetwork.get((ServerShip)ship);
            if (network != null) {
               AIVehicleBlackboard blackboard = network.getAttachedData().get(AI_INFO);
               if (blackboard != null && blackboard.hired) {
                  return false;
               }
            }

            Vector3dc posShip = ship.getTransform().getPositionInWorld();
            double manhattanDistant = Math.abs(posShip.x() - playerPos.m_7096_()) + Math.abs(posShip.z() - playerPos.m_7094_());
            return manhattanDistant < 1600.0;
         }
      }).toList().size();
   }

   public static List<ServerShip> getAIShipsAround(ServerLevel level, Vec3 playerPos, double radius) {
      return AIServer.MANAGER.getAllShips().stream().filter(ship -> {
         if (!AIServer.MANAGER.isAI(ship.getId())) {
            return false;
         } else if (AIServer.MANAGER.isInPool(ship.getId())) {
            return false;
         } else {
            AIBlockNetwork network = AIBlockNetwork.get(ship);
            if (network != null) {
               AIVehicleBlackboard blackboard = network.getAttachedData().get(AI_INFO);
               if (blackboard != null && blackboard.hired) {
                  return false;
               }
            }

            Vector3dc posShip = ship.getTransform().getPositionInWorld();
            double manhattanDistant = Math.abs(posShip.x() - playerPos.m_7096_()) + Math.abs(posShip.z() - playerPos.m_7094_());
            return manhattanDistant < radius;
         }
      }).toList();
   }

   public static AIVehicleBlackboard mergeInfoFromSpawn(AIVehicleUnit vehicle, AIVehicleBlackboard blackboard) {
      blackboard.namespace = vehicle.namespace;
      blackboard.name = vehicle.name;
      blackboard.type = vehicle.vehicleType;
      blackboard.strength = vehicle.strengthReference;
      blackboard.generateDistance = vehicle.generateDistance;
      return blackboard;
   }

   public static AIVehicleBlackboard mergeInfoFromCarrier(AIVehicleBlackboard vehicle, AIVehicleBlackboard carrier) {
      vehicle.hasBelonging = carrier.hasBelonging;
      vehicle.belongs = carrier.belongs;
      vehicle.faction = carrier.faction;
      vehicle.allies = carrier.allies;
      vehicle.targetingType = carrier.targetingType;
      return vehicle;
   }

   public static List<AIVehicleUnit> filterVehicleFromBattleType(BattleType battleType, List<AIVehicleUnit> allAvailableVehicles) {
      List<AIVehicleUnit> vehicles;
      if (battleType.equals(BattleType.NAVAL)) {
         vehicles = filterVehiclesFromType(allAvailableVehicles, "taov_core:ship");
      } else if (battleType.equals(BattleType.AIR_STRIKE)) {
         vehicles = filterVehiclesFromType(allAvailableVehicles, "taov_core:aircraft");
      } else {
         vehicles = allAvailableVehicles;
      }

      return vehicles;
   }

   public static Optional<Vec3> getSpawnPosFromVehicleType(AIVehicleUnit vehicle, Vec3 playerPos, double seaLevel, ServerLevel sLevel) {
      Vec3 spawnPos;
      if (vehicle.vehicleType.equals("taov_core:ship")) {
         spawnPos = findGenerationPoint(playerPos, seaLevel, vehicle.generateDistance);
         BlockPos spawnBlockPos = new BlockPos((int)spawnPos.m_7096_(), (int)spawnPos.m_7098_(), (int)spawnPos.m_7094_());
         int trial = 0;

         while (true) {
            trial++;
            if (checkInBiome(BiomeTags.f_207603_, spawnBlockPos, sLevel) && !isPointSolid(spawnBlockPos, 3, 4, sLevel)) {
               break;
            }

            spawnPos = findGenerationPoint(playerPos, seaLevel, vehicle.generateDistance);
            spawnBlockPos = new BlockPos((int)spawnPos.m_7096_(), (int)spawnPos.m_7098_(), (int)spawnPos.m_7094_());
            if (trial >= 3) {
               return Optional.empty();
            }
         }
      } else {
         spawnPos = findGenerationPoint(playerPos, playerPos.f_82480_ + 80.0, vehicle.generateDistance);
      }

      return Optional.of(spawnPos);
   }

   public static boolean eligibleToRemoveInCommon(ServerShip ship) {
      long id = ship.getId();
      if (!AIServer.MANAGER.isAI(id)) {
         return false;
      } else {
         AIBlockNetwork network = AIBlockNetwork.get(ship);
         if (network == null) {
            return false;
         } else {
            AIVehicleBlackboard vehicleInfo = network.getAttachedData().get(AI_INFO);
            return vehicleInfo == null ? true : !vehicleInfo.hasBelonging && !vehicleInfo.isInBattle && !vehicleInfo.isFriendly;
         }
      }
   }

   public static boolean shouldGenerateBomber(TaovIslandStatsData island) {
      if (island.properties.islandLevel < 3) {
         return false;
      } else {
         double chance = 0.0;
         List<BuildingData> buildings = TaovIslandUtils.collectBuildings(island);

         for (AirportBuildingData airport : TaovIslandUtils.getBuildingsByType(buildings, BuildingType.AIRPORT)) {
            chance += (airport.bombers - 1.0) * 0.12;
         }

         return Math.random() < chance;
      }
   }

   public static double getFactionProtectRange(IslandPlayerRelationData relation) {
      double friendliness = relation.friendliness;
      return friendliness * 320.0 + 350.0;
   }

   public static double getAircraftGenerationChance(double playerY) {
      return (playerY - 100.0) / 140.0;
   }

   public static AIVehicleBlackboard createAllyVehicle(AIVehicleUnit vehicle, ServerLevel level, String teamKey, String type) {
      AIVehicleBlackboard blackboard = AIVehicleBlackboard.getDefault();
      mergeInfoFromSpawn(vehicle, blackboard);
      blackboard.targetingType = AITargetingTypes.HIRED;
      blackboard.allies.add(teamKey);
      blackboard.hired = true;
      blackboard.team = teamKey;
      blackboard.dropLoots = false;
      blackboard.maxTime = 300;
      blackboard.type = type;
      double aiStrength = 0.75;
      TaovPlayerStatsData playerData = TaovPlayerStatsStorage.get(level).getOrCreate(teamKey);
      if (playerData.allied) {
         blackboard.hasBelonging = true;
         blackboard.faction = playerData.allyFactionId;
         TaovFactionData faction = TaovFactionStorage.get(level).get(playerData.allyFactionId);
         if (faction != null) {
            aiStrength *= faction.factionPreference.shipRecruitModifier();
         }
      }

      aiStrength += playerData.teamBuffs.aiStrengthBuff;
      blackboard.maxTime = blackboard.maxTime + playerData.teamBuffs.additionAiDuration;
      blackboard.buffLevel = aiStrength;
      return blackboard;
   }

   public static AISpawnResult generateAlly(AIVehicleUnit vehicleType, ServerLevel level, String teamKey, Vec3 pos, String type, ServerPlayer player) {
      TaovTeamShipdockStorage shipdockStorage = TaovTeamShipdockStorage.get(level);
      TaovTeamShipdockData shipdockData = shipdockStorage.getOrCreate(teamKey);
      AIVehicleUnit toSpawn = null;

      for (AIVehicleUnit vehicle : shipdockData.reserved) {
         if (vehicle.namespace.equals(vehicleType.namespace) && vehicle.name.equals(vehicleType.name)) {
            toSpawn = vehicle;
            break;
         }
      }

      if (toSpawn == null) {
         player.m_213846_(Component.m_237115_("message.taov_core.deploy_ally.fail.no_such_vehicle"));
         return AISpawnResult.NOT_AVAILABLE;
      } else {
         AIVehicleBlackboard blackboard = createAllyVehicle(toSpawn, level, teamKey, type);
         AISpawnResult result = spawnVehicleFromUnit(toSpawn, pos, level, blackboard);
         if (result.status.equals(AISpawnResult.Status.SUCCESS)) {
            shipdockData.reserved.remove(toSpawn);
            shipdockData.deployed.add(toSpawn);
            shipdockData.deployedShipId.add(result.id);
            shipdockStorage.m_77762_();
            player.m_213846_(Component.m_237115_("message.taov_core.deploy_ally.success"));
            return result;
         } else {
            player.m_213846_(Component.m_237115_("message.taov_core.deploy_ally.fail.generate_fail"));
            return AISpawnResult.NOT_AVAILABLE;
         }
      }
   }

   public static boolean checkAllyGeneratePosition(Vec3 pos, ServerPlayer player, ServerLevel level) {
      BlockPos bp = new BlockPos((int)pos.m_7096_(), (int)pos.m_7098_(), (int)pos.m_7094_());
      AABB nearbyBox = AABB.m_165882_(bp.m_252807_(), 100.0, 50.0, 100.0);
      if (VSGameUtilsKt.getShipsIntersecting(level, nearbyBox).iterator().hasNext()) {
         player.m_213846_(Component.m_237115_("message.taov_core.deploy_ally.fail.invalid_pos"));
         return false;
      } else if (!checkInBiome(BiomeTags.f_207603_, bp, level)) {
         player.m_213846_(Component.m_237115_("message.taov_core.deploy_ally.fail.invalid_pos"));
         return false;
      } else {
         return true;
      }
   }

   public static boolean checkShipDeployed(long id) {
      return !AIServer.MANAGER.isAI(id) ? false : !AIServer.MANAGER.isInPool(id);
   }
}
