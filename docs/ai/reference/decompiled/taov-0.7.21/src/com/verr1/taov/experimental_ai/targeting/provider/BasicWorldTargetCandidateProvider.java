package com.verr1.taov.experimental_ai.targeting.provider;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.receiver.PeripheralInterfaceBlockEntity;
import com.verr1.controlcraft.content.blocks.spinalyzer.SpinalyzerBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import com.verr1.controlcraft.content.cctweaked.peripheral.SpinalyzerPeripheral;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.managers.PeripheralNetwork.PeripheralKey;
import com.verr1.taov.blocks.cannon_control.big_cannon.AITarget;
import com.verr1.taov.blocks.cannon_control.big_cannon.TargetStatus;
import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.config.AIConfigScope;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetCandidate;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetProfile;
import com.verr1.taov.foundation.threat_eval.ShipThreatService;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.unstable.AIServer;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraftforge.common.util.FakePlayer;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;

@AIConfigScope("targeting.provider")
public final class BasicWorldTargetCandidateProvider implements AirTargetCandidateProvider {
   public static final String DEBUG_ATTACK_SOURCE_ID = "debug_attack_target";
   public static final String DEBUG_THREAT_SOURCE_ID = "debug_threat_target";
   private static final double DEBUG_TARGET_PRIORITY_BIAS = 4096.0;
   @AIParam(
      key = "searchRange",
      description = "Maximum range for acquiring attack targets.",
      min = 1.0
   )
   private double searchRange = 500.0;
   @AIParam(
      key = "includePlayers",
      description = "Allow player targets to enter the candidate set."
   )
   private boolean includePlayers = true;
   @AIParam(
      key = "includeShips",
      description = "Allow ship targets to enter the candidate set."
   )
   private boolean includeShips = true;
   @AIParam(
      key = "maxCandidates",
      description = "Keep at most this many nearest candidates after collection.",
      min = 1.0
   )
   private int maxCandidates = 32;
   @AIParam(
      key = "playerGroundHeight",
      description = "Treat players below this AGL as ground targets.",
      min = 0.0
   )
   private double playerGroundHeight = 20.0;
   @AIParam(
      key = "shipGroundHeight",
      description = "Treat ships below this AGL as ground or sea targets.",
      min = 0.0
   )
   private double shipGroundHeight = 40.0;
   @AIParam(
      key = "slowRatio",
      description = "Targets slower than idealSpeed * slowRatio are flagged as slow.",
      min = 0.0
   )
   private double slowRatio = 0.5;
   @AIParam(
      key = "seaMargin",
      description = "Terrain within sea level plus this margin counts as sea.",
      min = 0.0
   )
   private int seaMargin = 2;
   @AIParam(
      key = "bigShipExtent",
      description = "Ships with max AABB extent above this are flagged as big.",
      min = 0.0
   )
   private double bigShipExtent = 32.0;
   @AIParam(
      key = "shipPriorityBias",
      description = "Base score bias applied to ship targets."
   )
   private double shipPriorityBias = 1.0;
   @AIParam(
      key = "shipThreatWeight",
      description = "Threat score multiplier applied to offensive ship blocks."
   )
   private double shipThreatWeight = 1.25;
   @AIParam(
      key = "shipResourceThreatWeight",
      description = "Threat score multiplier applied to ship resource blocks."
   )
   private double shipResourceThreatWeight = 0.35;
   @AIParam(
      key = "shipWeaknessThreatWeight",
      description = "Threat score multiplier applied to weak ship infrastructure."
   )
   private double shipWeaknessThreatWeight = 0.0;
   @AIParam(
      key = "playerPriorityBias",
      description = "Base score bias applied to player targets."
   )
   private double playerPriorityBias = 0.0;

   @Override
   public List<AirTargetCandidate> candidates(AiAirBlockEntity entity, AirSenseFrame sense, AirPerception perception) {
      if (entity != null && entity.m_58904_() instanceof ServerLevel level) {
         List var9 = this.collectDebugCandidates(entity, level);
         ArrayList worldCandidates = new ArrayList();
         Set<UUID> ignoredPlayerIds = this.includePlayers ? this.ignoredPlayerIds(entity, level) : Set.of();
         if (this.includePlayers) {
            this.collectPlayers(entity, sense, ignoredPlayerIds, worldCandidates);
         }

         if (this.includeShips) {
            this.collectShips(entity, sense, worldCandidates);
         }

         worldCandidates.sort(Comparator.comparingDouble(candidate -> this.distanceTo(sense.position(), candidate.target().position())));
         if (worldCandidates.size() > this.maxCandidates) {
            worldCandidates = new ArrayList(worldCandidates.subList(0, this.maxCandidates));
         }

         List<AirTargetCandidate> results = new ArrayList<>(var9.size() + worldCandidates.size());
         results.addAll(var9);
         results.addAll(worldCandidates);
         entity.debugTrace()
            .scope("targeting.provider")
            .observe(
               1,
               "candidateCount",
               results.size(),
               "debug=" + var9.size(),
               "players=" + this.includePlayers,
               "ships=" + this.includeShips,
               "range=" + this.searchRange
            );
         return List.copyOf(results);
      } else {
         return List.of();
      }
   }

   private void collectPlayers(AiAirBlockEntity entity, AirSenseFrame sense, Set<UUID> ignoredPlayerIds, List<AirTargetCandidate> results) {
      entity.level()
         .m_8795_(player -> this.isPlayerCandidate(player, sense.position(), ignoredPlayerIds))
         .forEach(player -> results.add(this.buildPlayerCandidate(entity, sense, player)));
   }

   private void collectShips(AiAirBlockEntity entity, AirSenseFrame sense, List<AirTargetCandidate> results) {
      for (ServerShip ship : AIServer.MANAGER.getAllShips()) {
         if (ship.getId() != entity.getShipOrGroundID() && !AIServer.MANAGER.isAI(ship.getId())) {
            Vector3dc position = ship.getTransform().getPositionInWorld();
            if (!(this.distanceTo(sense.position(), position) > this.searchRange)) {
               results.add(this.buildShipCandidate(entity, sense, ship));
            }
         }
      }
   }

   private boolean isPlayerCandidate(ServerPlayer player, Vector3dc selfPosition, Set<UUID> ignoredPlayerIds) {
      if (player == null || player instanceof FakePlayer || player.m_5833_()) {
         return false;
      } else if (ignoredPlayerIds.contains(player.m_20148_())) {
         return false;
      } else {
         Vector3d targetPosition = new Vector3d(player.m_20185_(), player.m_20186_(), player.m_20189_());
         return this.distanceTo(selfPosition, targetPosition) <= this.searchRange;
      }
   }

   private Set<UUID> ignoredPlayerIds(AiAirBlockEntity entity, ServerLevel level) {
      long selfShipId = entity.getShipOrGroundID();
      return selfShipId <= 0L ? Set.of() : ProjectileTracker.dragBy(selfShipId, level).stream().<UUID>map(Entity::m_20148_).collect(Collectors.toSet());
   }

   private AirTargetCandidate buildPlayerCandidate(AiAirBlockEntity entity, AirSenseFrame sense, ServerPlayer player) {
      AITarget target = new AITarget();
      target.setAsPlayer(player);
      Vector3dc position = target.position();
      double groundY = this.groundHeight(entity, position);
      double agl = position.y() - groundY;
      boolean ground = agl <= this.playerGroundHeight;
      boolean sea = ground && groundY <= (double)(entity.level().m_5736_() + this.seaMargin);
      boolean slow = target.velocity().length() <= sense.idealSpeed() * this.slowRatio;
      return new AirTargetCandidate(
         "player:" + player.m_20148_(), "server_player", target, new AirTargetProfile(!ground, sea, ground, slow, false), this.playerPriorityBias
      );
   }

   private AirTargetCandidate buildShipCandidate(AiAirBlockEntity entity, AirSenseFrame sense, ServerShip ship) {
      AITarget target = new AITarget();
      target.setAsShip(ship);
      Vector3dc position = target.position();
      double groundY = this.groundHeight(entity, position);
      double agl = position.y() - groundY;
      boolean ground = agl <= this.shipGroundHeight;
      boolean sea = ground && groundY <= (double)(entity.level().m_5736_() + this.seaMargin);
      boolean slow = target.velocity().length() <= sense.idealSpeed() * this.slowRatio;
      boolean big = this.isBigShip(ship);
      double threatBias = ShipThreatService.computeTargetingBias(ship, this.shipThreatWeight, this.shipResourceThreatWeight, this.shipWeaknessThreatWeight);
      return new AirTargetCandidate(
         "ship:" + ship.getId(), "server_ship", target, new AirTargetProfile(!ground, sea, ground, slow, big), this.shipPriorityBias + threatBias
      );
   }

   private List<AirTargetCandidate> collectDebugCandidates(AiAirBlockEntity entity, ServerLevel level) {
      List<AirTargetCandidate> debugCandidates = new ArrayList<>(2);
      AirTargetCandidate attackDebugCandidate = this.buildDebugCandidate(entity, level, entity.debugTargetName(), "debug_attack_target", "attack");
      if (attackDebugCandidate != null) {
         debugCandidates.add(attackDebugCandidate);
      }

      AirTargetCandidate threatDebugCandidate = this.buildDebugCandidate(entity, level, entity.debugThreatTargetName(), "debug_threat_target", "threat");
      if (threatDebugCandidate != null) {
         debugCandidates.add(threatDebugCandidate);
      }

      return debugCandidates;
   }

   private AirTargetCandidate buildDebugCandidate(AiAirBlockEntity entity, ServerLevel level, String debugTargetName, String sourceId, String debugRole) {
      if (debugTargetName != null && !debugTargetName.isBlank()) {
         Vector3dc[] debugTarget = this.resolveDebugTarget(debugTargetName);
         if (debugTarget == null) {
            entity.debugTrace().scope("targeting.provider").observe(1, "debugTargetResolution", debugRole + ":missing:" + debugTargetName);
            return null;
         } else {
            entity.debugTrace().scope("targeting.provider").observe(1, "debugTargetResolution", debugRole + ":resolved:" + debugTargetName);
            AITarget target = new AITarget();
            target.setArbitrary(debugTarget[1], level, TargetStatus.SHIP_LOCATION);
            double groundY = this.groundHeight(entity, debugTarget[0]);
            double agl = debugTarget[1].y() - groundY;
            boolean ground = agl <= this.shipGroundHeight;
            boolean sea = ground && groundY <= (double)(entity.level().m_5736_() + this.seaMargin);
            boolean slow = true;
            return new AirTargetCandidate(
               "debug:" + debugRole + ":" + debugTargetName, sourceId, target, new AirTargetProfile(!ground, sea, ground, slow, true), 4096.0
            );
         }
      } else {
         return null;
      }
   }

   private Vector3dc[] resolveDebugTarget(String debugTargetName) {
      WorldBlockPos wpb = ControlCraftServer.CC_NETWORK.valid(new PeripheralKey(0L, debugTargetName));
      return wpb == null
         ? null
         : (Vector3dc[])BlockEntityGetter.INSTANCE
            .getBlockEntityAt(wpb, PeripheralInterfaceBlockEntity.class)
            .<IPeripheral>map(PeripheralInterfaceBlockEntity::attachedPeripheral)
            .filter(SpinalyzerPeripheral.class::isInstance)
            .map(SpinalyzerPeripheral.class::cast)
            .<SpinalyzerBlockEntity>map(AbstractAttachedPeripheral::getTarget)
            .map(sp -> new Vector3d[]{sp.position(), sp.positionModel()})
            .orElse(null);
   }

   private boolean isBigShip(ServerShip ship) {
      AABBic aabb = ship.getShipAABB();
      if (aabb == null) {
         return false;
      } else {
         int sizeX = aabb.maxX() - aabb.minX();
         int sizeY = aabb.maxY() - aabb.minY();
         int sizeZ = aabb.maxZ() - aabb.minZ();
         return (double)Math.max(sizeX, Math.max(sizeY, sizeZ)) >= this.bigShipExtent;
      }
   }

   private double groundHeight(AiAirBlockEntity entity, Vector3dc position) {
      return (double)entity.level().m_6924_(Types.WORLD_SURFACE, (int)position.x(), (int)position.z());
   }

   private double distanceTo(Vector3dc a, Vector3dc b) {
      return a.distance(b);
   }
}
