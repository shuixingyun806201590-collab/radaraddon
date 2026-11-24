package com.verr1.taov.misc.track;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.collect.Sets;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.mixinduck.ITrackableExplosion;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovTeamUtils;
import com.verr1.taov.workers.TimeCache;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.TimeUnit;
import kotlin.Pair;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.LoadedShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.BlockStateInfo;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.entity.ShipMountedToData;
import org.valkyrienskies.mod.common.entity.ShipMountedToDataProvider;
import org.valkyrienskies.mod.common.util.EntityDraggingInformation;
import org.valkyrienskies.mod.common.util.IEntityDraggingInformationProvider;

public class ProjectileTracker {
   public static final Serializer<List<Long>> LONG_SER = SerializeUtils.ofList(SerializeUtils.LONG);
   public static final String K_SOURCE = "source_ship_id";
   public static final String K_CLUSTER = "source_ship_cluster";
   public static final LoadingCache<Long, Set<Long>> CLUSTER_CACHE = CacheBuilder.newBuilder()
      .maximumSize(32L)
      .concurrencyLevel(4)
      .expireAfterAccess(2L, TimeUnit.SECONDS)
      .build(new CacheLoader<Long, Set<Long>>() {
         @NotNull
         public Set<Long> load(@NotNull Long key) throws Exception {
            return ConstraintClusterUtil.clusterOf(key);
         }
      });

   public static List<ServerPlayer> dragBy(long id, ServerLevel level) {
      CLUSTER_CACHE.getUnchecked(id);
      Set<Long> ships = (Set<Long>)CLUSTER_CACHE.getUnchecked(id);
      Set<Long> finalShips = (Set<Long>)(ships.isEmpty() ? Sets.newHashSet(new Long[]{id}) : ships);
      List<ServerPlayer> players = level.m_7654_().m_6846_().m_11314_();
      return players.stream().filter(p -> finalShips.contains(info(p))).toList();
   }

   public static long info(Entity player) {
      if (player == null) {
         return -1L;
      } else {
         ShipMountedToData shipMountedToData = getShipMountedToData(player, 0.0F);
         if (shipMountedToData != null) {
            return shipMountedToData.getShipMountedTo().getId();
         } else {
            EntityDraggingInformation info = ((IEntityDraggingInformationProvider)player).getDraggingInformation();
            if (info.isEntityBeingDraggedByAShip()) {
               Long shipId = info.getLastShipStoodOn();
               if (shipId != null) {
                  return shipId;
               }
            }

            return -1L;
         }
      }
   }

   public static void addContribution(ServerShip ship, Map<String, Double> contributions) {
      AIBlockNetwork network = AIBlockNetwork.get(ship);
      if (network != null) {
         AIVehicleBlackboard vehicleInfo = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
         if (vehicleInfo != null) {
            for (Entry<String, Double> entry : contributions.entrySet()) {
               vehicleInfo.contribution.merge(entry.getKey(), entry.getValue(), Double::sum);
            }
         }
      }
   }

   public static ShipMountedToData getShipMountedToData(Entity entity, float partialTicks) {
      Entity vehicle = entity.m_20202_();
      if (vehicle == null) {
         return null;
      } else if (vehicle instanceof ShipMountedToDataProvider ve) {
         return ve.provideShipMountedToData(entity, partialTicks);
      } else {
         LoadedShip shipObjectEntityMountedTo = VSGameUtilsKt.getShipObjectManagingPos(entity.m_9236_(), ValkyrienSkies.toJOML(vehicle.m_20182_()));
         if (shipObjectEntityMountedTo == null) {
            return null;
         } else {
            Vector3d mountedPosInShip = ValkyrienSkies.toJOML(vehicle.m_20318_(partialTicks).m_82520_(0.0, vehicle.m_6048_() + entity.m_6049_(), 0.0));
            return new ShipMountedToData(shipObjectEntityMountedTo, mountedPosInShip);
         }
      }
   }

   public static void onExplosionDetonate(Explosion exp, Level level) {
      if (!level.f_46443_) {
         if (exp instanceof ITrackableExplosion track) {
            double m = track.taovmod$destroyedMass();
            if (m < 1.0) {
               return;
            }

            Entity cause = exp.getExploder();
            if (cause == null) {
               return;
            }

            CompoundTag tag = cause.getPersistentData();
            if (tag.m_128441_("source_ship_id")) {
               long id = tag.m_128454_("source_ship_id");
               notifyDamageNumbers(level, id, m);
               if (AIServer.MANAGER.isAI(id)) {
                  Optional<ServerShip> selfShipOpt = AIServer.MANAGER.getShipOf(id);
                  if (selfShipOpt.isEmpty()) {
                     return;
                  }

                  ServerShip selfShip = selfShipOpt.get();
                  AIBlockNetwork network = AIBlockNetwork.get(selfShip);
                  if (network == null) {
                     return;
                  }

                  AIVehicleBlackboard selfBlackboard = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                  if (selfBlackboard == null || !selfBlackboard.hired) {
                     return;
                  }

                  String selfTeam = selfBlackboard.team;
                  countContribution(selfTeam, cause, m);
               } else {
                  TaovTeamShipsData shipData = TaovTeamShipsStorage.get((ServerLevel)level).get(id);
                  if (shipData != null) {
                     String team = shipData.teamId;
                     countContribution(team, cause, m);
                  } else {
                     countContributions(level, id, cause, m);
                  }
               }
            }
         }
      }
   }

   public static void onProjectilePenetrate(@NotNull Level level, @NotNull Entity cause, @NotNull BlockState state) {
      if (!level.f_46443_) {
         double m = Optional.ofNullable(BlockStateInfo.INSTANCE.get(state)).<Double>map(Pair::getFirst).orElse(2.0);
         CompoundTag tag = cause.getPersistentData();
         if (tag.m_128441_("source_ship_id")) {
            long id = tag.m_128454_("source_ship_id");
            notifyDamageNumbers(level, id, m);
            if (AIServer.MANAGER.isAI(id)) {
               Optional<ServerShip> selfShipOpt = AIServer.MANAGER.getShipOf(id);
               if (selfShipOpt.isEmpty()) {
                  return;
               }

               ServerShip selfShip = selfShipOpt.get();
               AIBlockNetwork network = AIBlockNetwork.get(selfShip);
               if (network == null) {
                  return;
               }

               AIVehicleBlackboard selfBlackboard = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
               if (selfBlackboard == null || !selfBlackboard.hired) {
                  return;
               }

               String selfTeam = selfBlackboard.team;
               countContribution(selfTeam, cause, m);
            } else {
               TaovTeamShipsData shipData = TaovTeamShipsStorage.get((ServerLevel)level).get(id);
               if (shipData != null) {
                  String team = shipData.teamId;
                  countContribution(team, cause, m);
               } else {
                  countContributions(level, id, cause, m);
               }
            }
         }
      }
   }

   public static void countContribution(String team, Entity cause, double m) {
      if (team != null && !team.isBlank() && !"none".equals(team)) {
         Optional<ServerShip> ship = AIServer.MANAGER.getShipIntersecting(cause.m_20191_().m_82400_(5.0));
         if (ship.isPresent()) {
            Map<String, Double> contribution = new HashMap<>();
            contribution.put(team, m);
            addContribution(ship.get(), contribution);
         }
      }
   }

   public static void notifyDamageNumbers(Level level, long sourceId, double m) {
      dragBy(sourceId, (ServerLevel)level).forEach(p -> ProjectileTrackerServer.getTracker(p.m_20148_()).update(m, TimeCache.time()));
   }

   public static void countContributions(Level level, long sourceId, Entity cause, double m) {
      List<String> allTeams = new ArrayList<>();
      dragBy(sourceId, (ServerLevel)level).forEach(p -> allTeams.add(TaovTeamUtils.getPlayerDataKey(p)));
      if (!allTeams.isEmpty()) {
         Optional<ServerShip> ship = AIServer.MANAGER.getShipIntersecting(cause.m_20191_().m_82400_(5.0));
         if (ship.isPresent()) {
            int size = allTeams.size();
            Map<String, Double> contribution = new HashMap<>();

            for (String team : allTeams) {
               contribution.put(team, m / (double)size);
            }

            addContribution(ship.get(), contribution);
         }
      }
   }
}
