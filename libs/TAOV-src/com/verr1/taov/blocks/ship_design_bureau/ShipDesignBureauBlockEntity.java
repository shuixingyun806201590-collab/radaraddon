package com.verr1.taov.blocks.ship_design_bureau;

import com.verr1.taov.Config;
import com.verr1.taov.blocks.TaovIslandBase;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamShipdockData;
import com.verr1.taov.foundation.data.TaovTeamShipdockStorage;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.data.islands.buildings.ShipdockBuildingData;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovTeamUtils;
import com.verr1.taov.util.TaovTradeUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class ShipDesignBureauBlockEntity extends TaovIslandBase {
   public ShipDesignBureauBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   public Map<Long, ShipDesignBureauTransfer> getAllyShipdock(List<TaovIslandStatsData> islands) {
      Map<Long, ShipDesignBureauTransfer> buildings = new HashMap<>();

      for (TaovIslandStatsData island : islands) {
         List<BuildingData> shipdocks = TaovIslandUtils.getBuildingsByType(TaovIslandUtils.collectBuildings(island), BuildingType.SHIPYARD);
         buildings.put(island.pos.m_121878_(), new ShipDesignBureauTransfer(shipdocks, island.name, island.second_name));
      }

      return buildings;
   }

   public List<TaovIslandStatsData> snapAllyIslands(ServerPlayer player, TaovFactionData faction) {
      List<TaovIslandStatsData> islands = new ArrayList<>();
      if (faction == null) {
         return islands;
      } else {
         TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(this.level());

         for (long islandKey : faction.islands) {
            TaovIslandStatsData island = islandStorage.get(islandKey);
            if (island != null) {
               islands.add(island);
            }
         }

         return islands;
      }
   }

   public TaovFactionData getPlayerFactionNullable(ServerPlayer player) {
      String playerKey = TaovTeamUtils.getPlayerDataKey(player);
      TaovPlayerStatsData playerData = TaovPlayerStatsStorage.get(this.level()).getOrCreate(playerKey);
      return !playerData.allied ? null : TaovFactionStorage.get(this.level()).get(playerData.allyFactionId);
   }

   public void setShipOrder(long islandKey, long shipdockPos, AIVehicleUnit vehicle, boolean isMetropolitan, ServerPlayer player) {
      TaovTeamShipdockData teamShipdock = TaovTeamShipdockStorage.get(this.level()).getOrCreate(TaovTeamUtils.getPlayerDataKey(player));
      if (teamShipdock.reserved.size() + teamShipdock.deployed.size() <= (Integer)Config.MAX_TEAM_SHIPDOCK.get()) {
         Inventory inv = player.m_150109_();
         TaovFactionData faction = this.getPlayerFactionNullable(player);
         if (faction != null) {
            FactionPreference preference = faction.factionPreference;
            double priceModifier = preference.shipPriceModifier();
            int price = (int)((double)TaovIslandUtils.getShipdockPriceFromStrength(vehicle.strengthReference) * priceModifier);
            int ironCost = (int)((double)TaovIslandUtils.getShipdockIronFromStrength(vehicle.strengthReference) * priceModifier);
            int coalCost = (int)((double)TaovIslandUtils.getShipdockCoalFromStrength(vehicle.strengthReference) * priceModifier);
            int slateSteelCost = 0;
            if (vehicle.strengthReference >= 100) {
               slateSteelCost = (int)((double)TaovIslandUtils.getShipdockSlateSteelFromStrength(vehicle.strengthReference) * priceModifier);
            }

            String playerTeam = TaovTeamUtils.getPlayerDataKey(player);
            TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(this.level());
            TaovIslandStatsData island = islandStorage.get(islandKey);
            if (island != null) {
               for (ShipdockBuildingData shipdock : TaovIslandUtils.getBuildingsByType(TaovIslandUtils.collectBuildings(island), BuildingType.SHIPYARD)) {
                  if (shipdock.pos.m_121878_() == shipdockPos) {
                     if (!shipdock.isEmpty && (!isMetropolitan || shipdock.isOrder)) {
                        break;
                     }

                     if (TaovTradeUtils.countCoalInPack(inv) < coalCost
                        || TaovTradeUtils.countIronInPack(inv) < ironCost
                        || TaovTradeUtils.countEmeraldsInPack(inv) < price
                        || TaovTradeUtils.countSlateSteelInPack(inv) < slateSteelCost) {
                        return;
                     }

                     TaovTradeUtils.consumeCoalInPack(player, coalCost);
                     TaovTradeUtils.consumeIronInPack(player, ironCost);
                     TaovTradeUtils.consumeEmeraldsInPack(player, price);
                     TaovTradeUtils.consumeSlateSteelInPack(player, slateSteelCost);
                     IslandShipdockUnit shipdockUnit = new IslandShipdockUnit(
                        vehicle.namespace,
                        vehicle.name,
                        vehicle.vehicleType,
                        vehicle.strengthReference,
                        vehicle.profession,
                        vehicle.weight,
                        vehicle.generateDistance,
                        TaovIslandUtils.getShipdockCostFromStrength(vehicle.strengthReference),
                        false
                     );
                     shipdock.shipdock = shipdockUnit;
                     shipdock.isOrder = true;
                     shipdock.completion *= 0.4;
                     shipdock.orderTeam = playerTeam;
                     shipdock.isEmpty = false;
                     islandStorage.m_77762_();
                     break;
                  }
               }
            }
         }
      }
   }

   public boolean getIsMetropolitan(ServerPlayer player) {
      String playerKey = TaovTeamUtils.getPlayerDataKey(player);
      TaovPlayerStatsData playerData = TaovPlayerStatsStorage.get(this.level()).getOrCreate(playerKey);
      return playerData.isMetropolitan && playerData.allied;
   }

   public Map<Long, ShipDesignBureauTransfer> getAvailableShipdocks(ServerPlayer player, TaovFactionData faction) {
      return this.getAllyShipdock(this.snapAllyIslands(player, faction));
   }

   public List<AIVehicleUnit> getTeamConstructableVehicles(ServerPlayer player) {
      String playerKey = TaovTeamUtils.getPlayerDataKey(player);
      TaovTeamShipdockData shipdock = TaovTeamShipdockStorage.get(this.level()).getOrCreate(playerKey);
      return new ArrayList<>(shipdock.researched.values());
   }

   public void openScreen(ServerPlayer player) {
      TaovFactionData faction = this.getPlayerFactionNullable(player);
      if (faction == null) {
         player.m_213846_(Component.m_237115_("block.taov_core.ship_design_bureau.no_faction"));
      } else {
         List<AIVehicleUnit> vehicles = this.getTeamConstructableVehicles(player);
         if (!vehicles.isEmpty()) {
            Map<Long, ShipDesignBureauTransfer> shipdocks = this.getAvailableShipdocks(player, faction);
            boolean isMetropolitan = this.getIsMetropolitan(player);
            FactionPreference preference = faction.factionPreference;
            TaovNetworks.openShipDesignBureauTo(player, this.m_58899_(), vehicles, shipdocks, isMetropolitan, preference);
         }
      }
   }

   @Override
   public void scheduledTickServer(long time, int timeGap) {
   }

   @Override
   public void lazyTickServer() {
   }
}
