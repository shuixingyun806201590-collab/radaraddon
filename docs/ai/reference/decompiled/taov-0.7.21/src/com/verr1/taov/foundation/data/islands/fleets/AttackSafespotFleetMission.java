package com.verr1.taov.foundation.data.islands.fleets;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.foundation.type.world.IslandStatus;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMathUtils;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

public class AttackSafespotFleetMission extends AbstractFleetMission implements IConflictFleetMission {
   public static final String ID = "taov:attack_safespot";
   public long safespotPos;
   public String playerKey = "";

   public AttackSafespotFleetMission(boolean completed) {
      super(completed);
   }

   public static AttackSafespotFleetMission of(long safespotPos, String playerKey) {
      AttackSafespotFleetMission mission = new AttackSafespotFleetMission(false);
      mission.safespotPos = safespotPos;
      mission.playerKey = playerKey;
      return mission;
   }

   @Override
   public String typeId() {
      return "taov:attack_safespot";
   }

   @Override
   public String getConflictTeam() {
      return this.playerKey;
   }

   @Override
   public List<Component> getDisplayText() {
      List<Component> displayText = new ArrayList<>();
      BlockPos target = BlockPos.m_122022_(this.safespotPos);
      displayText.add(Component.m_237110_(FLEET_MISSION_PREFIX + ".attack_safespot", new Object[]{target.m_123341_(), target.m_123343_()}));
      return displayText;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128356_("safespotPos", this.safespotPos);
      tag.m_128359_("playerKey", this.playerKey);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.safespotPos = tag.m_128454_("safespotPos");
      this.playerKey = tag.m_128461_("playerKey");
   }

   @Override
   public boolean initializeFromFaction(TaovFactionData owner, ServerLevel level) {
      if (owner != null && !owner.islands.isEmpty()) {
         List<String> atWarTeams = new ArrayList<>();
         owner.playerRelations.forEach((key, relation) -> {
            if (relation.status == IslandStatus.CONFLICT && relation.timeLeft > 30) {
               atWarTeams.add(key);
            }
         });
         if (atWarTeams.isEmpty()) {
            return false;
         } else {
            String targetTeam = TaovMathUtils.getRandomFromList(atWarTeams);
            if (targetTeam == null) {
               return false;
            } else {
               TaovSafeSpotData targetSafespot = null;
               ObjectIterator startPos = TaovSafeSpotStorage.get(level).getMap().values().iterator();

               while (startPos.hasNext()) {
                  TaovSafeSpotData safespot = (TaovSafeSpotData)startPos.next();
                  if (targetTeam.equals(safespot.owner) && (targetSafespot == null || safespot.harborLevel > targetSafespot.harborLevel)) {
                     targetSafespot = safespot;
                  }
               }

               if (targetSafespot == null) {
                  return false;
               } else {
                  BlockPos startPosx = BlockPos.m_122022_(TaovMathUtils.getRandomFromList(owner.islands));
                  TaovFleetData fleet = TaovFleetData.getDefault();
                  fleet.hasFaction = true;
                  fleet.factionId = owner.factionId;
                  fleet.range = 600.0;
                  fleet.pos = new Vec3((double)startPosx.m_123341_(), (double)startPosx.m_123342_(), (double)startPosx.m_123343_());
                  BlockPos destPos = targetSafespot.pos;
                  fleet.destinations.add(new Vec3((double)destPos.m_123341_(), (double)destPos.m_123342_(), (double)destPos.m_123343_()));
                  AttackSafespotFleetMission mission = of(destPos.m_121878_(), targetTeam);
                  TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);

                  for (long islandKey : owner.islands) {
                     TaovIslandStatsData island = islandStorage.get(islandKey);
                     if (island != null) {
                        Optional<IslandShipdockUnit> shipOpt = TaovIslandUtils.pickShipFromHarbor(island);
                        if (shipOpt.isPresent()) {
                           fleet.reservedShips.add(shipOpt.get().toAIVehicle());
                        }
                     }
                  }

                  int size = fleet.reservedShips.size();
                  fleet.vel = Math.max(Math.min(0.45 * Math.sqrt(owner.factionProperties.techLevel) / (double)(size + 1), 0.4), 0.0);
                  fleet.mission = mission;
                  TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);

                  while (fleetStorage.contains(fleet.fleetId)) {
                     fleet.fleetId = TaovMathUtils.randomKey(8);
                  }

                  owner.fleets.add(fleet.fleetId);
                  fleetStorage.put(fleet.fleetId, fleet);
                  return true;
               }
            }
         }
      } else {
         return false;
      }
   }

   @Override
   public boolean onMissionEnd(ServerLevel level, TaovFleetData fleet) {
      int totalStrength = 0;

      for (AIVehicleUnit data : fleet.reservedShips) {
         totalStrength += data.strengthReference;
      }

      for (AIVehicleUnit data : fleet.deployedShips) {
         totalStrength += data.strengthReference;
      }

      double attackerScale = (double)totalStrength / 500.0;
      TaovIslandUtils.attackSafespot(BlockPos.m_122022_(this.safespotPos), fleet.factionId, level, this.playerKey, attackerScale);
      return true;
   }
}
