package com.verr1.taov.items.economy_daily;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.util.TaovMathUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public record NewsEntry(String key, List<NewsArgs> args) {
   public static final String NEWS_LANG = "screen.taov_core.economy_daily.news";
   public static final Serializer<NewsEntry> SER = SerializeUtils.of(NewsEntry::serialize, NewsEntry::deserialize);
   public static final Serializer<List<NewsEntry>> LIST_SER = SerializeUtils.ofList(SER);

   public NewsEntry(String key, List<NewsArgs> args) {
      key = key == null ? "" : key;
      args = args == null ? List.of() : List.copyOf(args);
      this.key = key;
      this.args = args;
   }

   public static NewsEntry of(String key) {
      return new NewsEntry(key, List.of());
   }

   public static NewsEntry of(String key, NewsArgs... args) {
      return new NewsEntry(key, List.of(args));
   }

   public static NewsEntry of(String key, List<NewsArgs> args) {
      return new NewsEntry(key, args);
   }

   public static NewsEntry news(String suffix) {
      return of("screen.taov_core.economy_daily.news." + suffix);
   }

   public static NewsEntry news(String suffix, NewsArgs... args) {
      return of("screen.taov_core.economy_daily.news." + suffix, args);
   }

   public static NewsEntry news(String suffix, List<NewsArgs> args) {
      return of("screen.taov_core.economy_daily.news." + suffix, args);
   }

   public NewsEntry with(NewsArgs... extra) {
      List<NewsArgs> merged = new ArrayList<>(this.args);
      merged.addAll(List.of(extra));
      return new NewsEntry(this.key, merged);
   }

   public static List<Component> toComponents(List<NewsEntry> entries) {
      List<Component> out = new ArrayList<>(entries.size());

      for (NewsEntry entry : entries) {
         out.add(entry.toComponent());
      }

      return out;
   }

   public Component toComponent() {
      if (this.args.isEmpty()) {
         return Component.m_237115_(this.key);
      } else {
         Object[] resolved = new Object[this.args.size()];

         for (int i = 0; i < this.args.size(); i++) {
            resolved[i] = this.args.get(i).toComponent();
         }

         return Component.m_237110_(this.key, resolved);
      }
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("key", SerializeUtils.STRING.serialize(this.key))
         .withCompound("args", SerializeUtils.ofList(NewsArgs.SER).serialize(this.args))
         .build();
   }

   public static NewsEntry deserialize(CompoundTag tag) {
      return new NewsEntry(
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("key")),
         (List<NewsArgs>)SerializeUtils.ofList(NewsArgs.SER).deserialize(tag.m_128469_("args"))
      );
   }

   public static NewsEntry customAd(String content) {
      return of("screen.taov_core.one_slot", NewsArgs.raw(content));
   }

   public static NewsEntry randomAd() {
      int ad = TaovMathUtils.randIntInclusive(1, 16);
      return news("ads" + ad);
   }

   public static NewsEntry playerWin(String team, TaovFactionData faction, double invertChance) {
      if (Math.random() < invertChance) {
         return chiefdomWin(team, faction, -1.0);
      } else {
         int template = TaovMathUtils.randIntInclusive(1, 1);
         return news("player_win" + template, NewsArgs.team(team), NewsArgs.faction(faction.name1, faction.name2));
      }
   }

   public static NewsEntry battleStart(String team, TaovFactionData faction, double invertChance) {
      return Math.random() < invertChance
         ? news("battle_start_inv", NewsArgs.team(team), NewsArgs.faction(faction.name1, faction.name2))
         : news("battle_start", NewsArgs.team(team), NewsArgs.faction(faction.name1, faction.name2));
   }

   public static NewsEntry chiefdomWin(String team, TaovFactionData faction, double invertChance) {
      if (Math.random() < invertChance) {
         return playerWin(team, faction, -1.0);
      } else {
         int template = TaovMathUtils.randIntInclusive(1, 1);
         return news("chiefdom_win" + template, NewsArgs.team(team), NewsArgs.faction(faction.name1, faction.name2));
      }
   }

   public static NewsEntry shipDestroy(String team, AIVehicleBlackboard blackboard, double invertChance) {
      int template = TaovMathUtils.randIntInclusive(1, 8);
      return Math.random() < invertChance
         ? news("ship_destroy_inv" + template, NewsArgs.ship(blackboard.namespace, blackboard.name), NewsArgs.team(team))
         : news("ship_destroy" + template, NewsArgs.ship(blackboard.namespace, blackboard.name), NewsArgs.team(team));
   }

   public static NewsEntry newIsland(TaovIslandStatsData island, TaovFactionData faction) {
      return news("new_island", NewsArgs.faction(faction.name1, faction.name2), NewsArgs.island(island.name, island.second_name));
   }

   public static NewsEntry newFaction(TaovFactionData faction) {
      return news("new_faction", NewsArgs.faction(faction.name1, faction.name2));
   }

   public static NewsEntry islandTransfer(TaovIslandStatsData island, TaovFactionData from, TaovFactionData to, double invertChance) {
      return Math.random() < invertChance
         ? news(
            "island_transfer", NewsArgs.faction(to.name1, to.name2), NewsArgs.island(island.name, island.second_name), NewsArgs.faction(from.name1, from.name2)
         )
         : news(
            "island_transfer", NewsArgs.faction(from.name1, from.name2), NewsArgs.island(island.name, island.second_name), NewsArgs.faction(to.name1, to.name2)
         );
   }

   public static NewsEntry islandTransferFail(TaovIslandStatsData island, TaovFactionData from, TaovFactionData to, double invertChance) {
      return Math.random() < invertChance
         ? news(
            "island_transfer", NewsArgs.faction(from.name1, from.name2), NewsArgs.island(island.name, island.second_name), NewsArgs.faction(to.name1, to.name2)
         )
         : news("island_transfer_fail", NewsArgs.faction(to.name1, to.name2), NewsArgs.island(island.name, island.second_name));
   }

   public static NewsEntry islandTransferFailHalfway(TaovIslandStatsData island, TaovFactionData to, double invertChance) {
      return Math.random() < invertChance
         ? news("island_transfer_fail_halfway_inv", NewsArgs.faction(to.name1, to.name2), NewsArgs.island(island.name, island.second_name))
         : news("island_transfer_fail_halfway", NewsArgs.faction(to.name1, to.name2), NewsArgs.island(island.name, island.second_name));
   }

   public static NewsEntry islandRaid(TaovIslandStatsData island, TaovFactionData raider, double invertChance) {
      return Math.random() < invertChance
         ? news("island_raid_inv", NewsArgs.faction(raider.name1, raider.name2), NewsArgs.island(island.name, island.second_name))
         : news("island_raid", NewsArgs.faction(raider.name1, raider.name2), NewsArgs.island(island.name, island.second_name));
   }

   public static NewsEntry islandRaidFail(TaovIslandStatsData island, TaovFactionData raider, double invertChance) {
      return Math.random() < invertChance
         ? news("island_raid_fail_inv", NewsArgs.faction(raider.name1, raider.name2), NewsArgs.island(island.name, island.second_name))
         : news("island_raid_fail", NewsArgs.faction(raider.name1, raider.name2), NewsArgs.island(island.name, island.second_name));
   }

   public static NewsEntry islandRaidFailHalfway(TaovIslandStatsData island, TaovFactionData raider, double invertChance) {
      return Math.random() < invertChance
         ? news("island_raid_fail_halfway_inv", NewsArgs.faction(raider.name1, raider.name2), NewsArgs.island(island.name, island.second_name))
         : news("island_raid_fail_halfway", NewsArgs.faction(raider.name1, raider.name2), NewsArgs.island(island.name, island.second_name));
   }

   public static NewsEntry illegalTrade(ServerPlayer player, TaovIslandStatsData island, double invertChance) {
      if (Math.random() < invertChance) {
         int template = TaovMathUtils.randIntInclusive(1, 3);
         return news("island_incident" + template, NewsArgs.raw(player.m_6302_()), NewsArgs.island(island.name, island.second_name));
      } else {
         return news("illegal_trade", NewsArgs.raw(player.m_6302_()), NewsArgs.island(island.name, island.second_name));
      }
   }

   public static NewsEntry cargoFleetComplete(TaovFactionData owner, double invertChance) {
      if (Math.random() < invertChance) {
         return cargoFleetRobbed(owner, -1.0);
      } else {
         int template = TaovMathUtils.randIntInclusive(1, 4);
         return news("cargo_fleet_complete" + template, NewsArgs.faction(owner.name1, owner.name2));
      }
   }

   public static NewsEntry cargoFleetRobbed(TaovFactionData owner, double invertChance) {
      if (Math.random() < invertChance) {
         return cargoFleetComplete(owner, -1.0);
      } else {
         int template = TaovMathUtils.randIntInclusive(1, 4);
         return news("cargo_fleet_robbed" + template, NewsArgs.faction(owner.name1, owner.name2));
      }
   }

   public static NewsEntry techFleetComplete(TaovFactionData owner, double invertChance) {
      if (Math.random() < invertChance) {
         return techFleetRobbed(owner, -1.0);
      } else {
         int template = TaovMathUtils.randIntInclusive(1, 3);
         return news("tech_fleet_complete" + template, NewsArgs.faction(owner.name1, owner.name2));
      }
   }

   public static NewsEntry techFleetRobbed(TaovFactionData owner, double invertChance) {
      if (Math.random() < invertChance) {
         return techFleetComplete(owner, -1.0);
      } else {
         int template = TaovMathUtils.randIntInclusive(1, 4);
         return news("tech_fleet_robbed" + template, NewsArgs.faction(owner.name1, owner.name2));
      }
   }

   public static NewsEntry resourceFleetComplete(TaovFactionData owner, double invertChance) {
      if (Math.random() < invertChance) {
         return resourceFleetRobbed(owner, -1.0);
      } else {
         int template = TaovMathUtils.randIntInclusive(1, 3);
         return news("resource_fleet_complete" + template, NewsArgs.faction(owner.name1, owner.name2));
      }
   }

   public static NewsEntry resourceFleetRobbed(TaovFactionData owner, double invertChance) {
      if (Math.random() < invertChance) {
         return resourceFleetComplete(owner, -1.0);
      } else {
         int template = TaovMathUtils.randIntInclusive(1, 3);
         return news("resource_fleet_robbed" + template, NewsArgs.faction(owner.name1, owner.name2));
      }
   }

   public static NewsEntry shipRegister(String team, String name, double tonnage) {
      return news("ship_register", NewsArgs.team(team), NewsArgs.raw(name), NewsArgs.raw(tonnage));
   }

   public static NewsEntry shipRetire(String team, String name, double time) {
      return news("ship_retire", NewsArgs.team(team), NewsArgs.raw(name), NewsArgs.raw(time));
   }

   public static NewsEntry playerSurrender(ServerPlayer player, double invertChance) {
      return Math.random() < invertChance ? news("surrender_inv", NewsArgs.raw(player.m_6302_())) : news("surrender", NewsArgs.raw(player.m_6302_()));
   }

   public static NewsEntry islandShipStart(TaovIslandStatsData island, IslandShipdockUnit ship, double invertChance) {
      int template = TaovMathUtils.randIntInclusive(1, 3);
      return Math.random() < invertChance
         ? news("island_ship_start_inv" + template, NewsArgs.island(island.name, island.second_name), NewsArgs.ship(ship.namespace, ship.name))
         : news("island_ship_start" + template, NewsArgs.island(island.name, island.second_name), NewsArgs.ship(ship.namespace, ship.name));
   }

   public static NewsEntry islandShipComplete(TaovIslandStatsData island, IslandShipdockUnit ship, double invertChance) {
      int template = TaovMathUtils.randIntInclusive(1, 3);
      return Math.random() < invertChance
         ? news("island_ship_complete_inv" + template, NewsArgs.island(island.name, island.second_name), NewsArgs.ship(ship.namespace, ship.name))
         : news("island_ship_complete" + template, NewsArgs.island(island.name, island.second_name), NewsArgs.ship(ship.namespace, ship.name));
   }

   public static NewsEntry teamShipComplete(String team, IslandShipdockUnit ship, double invertChance) {
      int template = TaovMathUtils.randIntInclusive(1, 3);
      return Math.random() < invertChance
         ? news("team_ship_complete_inv" + template, NewsArgs.team(team), NewsArgs.ship(ship.namespace, ship.name))
         : news("team_ship_complete" + template, NewsArgs.team(team), NewsArgs.ship(ship.namespace, ship.name));
   }

   public static NewsEntry pacificationStart() {
      return news("pacification_start");
   }

   public static NewsEntry pacificationSuccess() {
      return news("pacification_success");
   }

   public static NewsEntry pacificationFail() {
      return news("pacification_fail");
   }
}
