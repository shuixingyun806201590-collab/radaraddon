/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.verr1.controlcraft.utils.CompoundTagBuilder
 *  com.verr1.controlcraft.utils.SerializeUtils
 *  com.verr1.controlcraft.utils.Serializer
 *  com.verr1.taov.foundation.data.battles.AIVehicleBlackboard
 *  com.verr1.taov.foundation.data.islands.TaovFactionData
 *  com.verr1.taov.foundation.data.islands.TaovIslandStatsData
 *  com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit
 *  com.verr1.taov.util.TaovMathUtils
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerPlayer
 */
package com.verr1.taov.items.economy_daily;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.items.economy_daily.NewsArgs;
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

    public NewsEntry {
        key = key == null ? "" : key;
        args = args == null ? List.of() : List.copyOf(args);
    }

    public static NewsEntry of(String key) {
        return new NewsEntry(key, List.of());
    }

    public static NewsEntry of(String key, NewsArgs ... args) {
        return new NewsEntry(key, List.of(args));
    }

    public static NewsEntry of(String key, List<NewsArgs> args) {
        return new NewsEntry(key, args);
    }

    public static NewsEntry news(String suffix) {
        return NewsEntry.of("screen.taov_core.economy_daily.news." + suffix);
    }

    public static NewsEntry news(String suffix, NewsArgs ... args) {
        return NewsEntry.of("screen.taov_core.economy_daily.news." + suffix, args);
    }

    public static NewsEntry news(String suffix, List<NewsArgs> args) {
        return NewsEntry.of("screen.taov_core.economy_daily.news." + suffix, args);
    }

    public NewsEntry with(NewsArgs ... extra) {
        ArrayList<NewsArgs> merged = new ArrayList<NewsArgs>(this.args);
        merged.addAll(List.of(extra));
        return new NewsEntry(this.key, merged);
    }

    public static List<Component> toComponents(List<NewsEntry> entries) {
        ArrayList<Component> out = new ArrayList<Component>(entries.size());
        for (NewsEntry entry : entries) {
            out.add(entry.toComponent());
        }
        return out;
    }

    public Component toComponent() {
        if (this.args.isEmpty()) {
            return Component.m_237115_((String)this.key);
        }
        Object[] resolved = new Object[this.args.size()];
        for (int i = 0; i < this.args.size(); ++i) {
            resolved[i] = this.args.get(i).toComponent();
        }
        return Component.m_237110_((String)this.key, (Object[])resolved);
    }

    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("key", SerializeUtils.STRING.serialize((Object)this.key)).withCompound("args", SerializeUtils.ofList(NewsArgs.SER).serialize(this.args)).build();
    }

    public static NewsEntry deserialize(CompoundTag tag) {
        return new NewsEntry((String)SerializeUtils.STRING.deserialize(tag.m_128469_("key")), (List)SerializeUtils.ofList(NewsArgs.SER).deserialize(tag.m_128469_("args")));
    }

    public static NewsEntry customAd(String content) {
        return NewsEntry.of("screen.taov_core.one_slot", NewsArgs.raw(content));
    }

    public static NewsEntry randomAd() {
        int ad = TaovMathUtils.randIntInclusive((int)1, (int)16);
        return NewsEntry.news("ads" + String.valueOf(ad));
    }

    public static NewsEntry playerWin(String team, TaovFactionData faction, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.chiefdomWin(team, faction, -1.0);
        }
        int template = TaovMathUtils.randIntInclusive((int)1, (int)1);
        return NewsEntry.news("player_win" + String.valueOf(template), NewsArgs.team(team), NewsArgs.faction(faction.name1, faction.name2));
    }

    public static NewsEntry battleStart(String team, TaovFactionData faction, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.news("battle_start_inv", NewsArgs.team(team), NewsArgs.faction(faction.name1, faction.name2));
        }
        return NewsEntry.news("battle_start", NewsArgs.team(team), NewsArgs.faction(faction.name1, faction.name2));
    }

    public static NewsEntry chiefdomWin(String team, TaovFactionData faction, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.playerWin(team, faction, -1.0);
        }
        int template = TaovMathUtils.randIntInclusive((int)1, (int)1);
        return NewsEntry.news("chiefdom_win" + String.valueOf(template), NewsArgs.team(team), NewsArgs.faction(faction.name1, faction.name2));
    }

    public static NewsEntry shipDestroy(String team, AIVehicleBlackboard blackboard, double invertChance) {
        int template = TaovMathUtils.randIntInclusive((int)1, (int)8);
        if (Math.random() < invertChance) {
            return NewsEntry.news("ship_destroy_inv" + template, NewsArgs.ship(blackboard.namespace, blackboard.name), NewsArgs.team(team));
        }
        return NewsEntry.news("ship_destroy" + template, NewsArgs.ship(blackboard.namespace, blackboard.name), NewsArgs.team(team));
    }

    public static NewsEntry newIsland(TaovIslandStatsData island, TaovFactionData faction) {
        return NewsEntry.news("new_island", NewsArgs.faction(faction.name1, faction.name2), NewsArgs.island(island.name, island.second_name));
    }

    public static NewsEntry newFaction(TaovFactionData faction) {
        return NewsEntry.news("new_faction", NewsArgs.faction(faction.name1, faction.name2));
    }

    public static NewsEntry islandTransfer(TaovIslandStatsData island, TaovFactionData from, TaovFactionData to, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.news("island_transfer", NewsArgs.faction(to.name1, to.name2), NewsArgs.island(island.name, island.second_name), NewsArgs.faction(from.name1, from.name2));
        }
        return NewsEntry.news("island_transfer", NewsArgs.faction(from.name1, from.name2), NewsArgs.island(island.name, island.second_name), NewsArgs.faction(to.name1, to.name2));
    }

    public static NewsEntry islandTransferFail(TaovIslandStatsData island, TaovFactionData from, TaovFactionData to, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.news("island_transfer", NewsArgs.faction(from.name1, from.name2), NewsArgs.island(island.name, island.second_name), NewsArgs.faction(to.name1, to.name2));
        }
        return NewsEntry.news("island_transfer_fail", NewsArgs.faction(to.name1, to.name2), NewsArgs.island(island.name, island.second_name));
    }

    public static NewsEntry islandTransferFailHalfway(TaovIslandStatsData island, TaovFactionData to, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.news("island_transfer_fail_halfway_inv", NewsArgs.faction(to.name1, to.name2), NewsArgs.island(island.name, island.second_name));
        }
        return NewsEntry.news("island_transfer_fail_halfway", NewsArgs.faction(to.name1, to.name2), NewsArgs.island(island.name, island.second_name));
    }

    public static NewsEntry islandRaid(TaovIslandStatsData island, TaovFactionData raider, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.news("island_raid_inv", NewsArgs.faction(raider.name1, raider.name2), NewsArgs.island(island.name, island.second_name));
        }
        return NewsEntry.news("island_raid", NewsArgs.faction(raider.name1, raider.name2), NewsArgs.island(island.name, island.second_name));
    }

    public static NewsEntry islandRaidFail(TaovIslandStatsData island, TaovFactionData raider, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.news("island_raid_fail_inv", NewsArgs.faction(raider.name1, raider.name2), NewsArgs.island(island.name, island.second_name));
        }
        return NewsEntry.news("island_raid_fail", NewsArgs.faction(raider.name1, raider.name2), NewsArgs.island(island.name, island.second_name));
    }

    public static NewsEntry islandRaidFailHalfway(TaovIslandStatsData island, TaovFactionData raider, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.news("island_raid_fail_halfway_inv", NewsArgs.faction(raider.name1, raider.name2), NewsArgs.island(island.name, island.second_name));
        }
        return NewsEntry.news("island_raid_fail_halfway", NewsArgs.faction(raider.name1, raider.name2), NewsArgs.island(island.name, island.second_name));
    }

    public static NewsEntry illegalTrade(ServerPlayer player, TaovIslandStatsData island, double invertChance) {
        if (Math.random() < invertChance) {
            int template = TaovMathUtils.randIntInclusive((int)1, (int)3);
            return NewsEntry.news("island_incident" + template, NewsArgs.raw(player.m_6302_()), NewsArgs.island(island.name, island.second_name));
        }
        return NewsEntry.news("illegal_trade", NewsArgs.raw(player.m_6302_()), NewsArgs.island(island.name, island.second_name));
    }

    public static NewsEntry cargoFleetComplete(TaovFactionData owner, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.cargoFleetRobbed(owner, -1.0);
        }
        int template = TaovMathUtils.randIntInclusive((int)1, (int)4);
        return NewsEntry.news("cargo_fleet_complete" + template, NewsArgs.faction(owner.name1, owner.name2));
    }

    public static NewsEntry cargoFleetRobbed(TaovFactionData owner, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.cargoFleetComplete(owner, -1.0);
        }
        int template = TaovMathUtils.randIntInclusive((int)1, (int)4);
        return NewsEntry.news("cargo_fleet_robbed" + template, NewsArgs.faction(owner.name1, owner.name2));
    }

    public static NewsEntry techFleetComplete(TaovFactionData owner, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.techFleetRobbed(owner, -1.0);
        }
        int template = TaovMathUtils.randIntInclusive((int)1, (int)3);
        return NewsEntry.news("tech_fleet_complete" + template, NewsArgs.faction(owner.name1, owner.name2));
    }

    public static NewsEntry techFleetRobbed(TaovFactionData owner, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.techFleetComplete(owner, -1.0);
        }
        int template = TaovMathUtils.randIntInclusive((int)1, (int)4);
        return NewsEntry.news("tech_fleet_robbed" + template, NewsArgs.faction(owner.name1, owner.name2));
    }

    public static NewsEntry resourceFleetComplete(TaovFactionData owner, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.resourceFleetRobbed(owner, -1.0);
        }
        int template = TaovMathUtils.randIntInclusive((int)1, (int)3);
        return NewsEntry.news("resource_fleet_complete" + template, NewsArgs.faction(owner.name1, owner.name2));
    }

    public static NewsEntry resourceFleetRobbed(TaovFactionData owner, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.resourceFleetComplete(owner, -1.0);
        }
        int template = TaovMathUtils.randIntInclusive((int)1, (int)3);
        return NewsEntry.news("resource_fleet_robbed" + template, NewsArgs.faction(owner.name1, owner.name2));
    }

    public static NewsEntry shipRegister(String team, String name, double tonnage) {
        return NewsEntry.news("ship_register", NewsArgs.team(team), NewsArgs.raw(name), NewsArgs.raw(tonnage));
    }

    public static NewsEntry shipRetire(String team, String name, double time) {
        return NewsEntry.news("ship_retire", NewsArgs.team(team), NewsArgs.raw(name), NewsArgs.raw(time));
    }

    public static NewsEntry playerSurrender(ServerPlayer player, double invertChance) {
        if (Math.random() < invertChance) {
            return NewsEntry.news("surrender_inv", NewsArgs.raw(player.m_6302_()));
        }
        return NewsEntry.news("surrender", NewsArgs.raw(player.m_6302_()));
    }

    public static NewsEntry islandShipStart(TaovIslandStatsData island, IslandShipdockUnit ship, double invertChance) {
        int template = TaovMathUtils.randIntInclusive((int)1, (int)3);
        if (Math.random() < invertChance) {
            return NewsEntry.news("island_ship_start_inv" + template, NewsArgs.island(island.name, island.second_name), NewsArgs.ship(ship.namespace, ship.name));
        }
        return NewsEntry.news("island_ship_start" + template, NewsArgs.island(island.name, island.second_name), NewsArgs.ship(ship.namespace, ship.name));
    }

    public static NewsEntry islandShipComplete(TaovIslandStatsData island, IslandShipdockUnit ship, double invertChance) {
        int template = TaovMathUtils.randIntInclusive((int)1, (int)3);
        if (Math.random() < invertChance) {
            return NewsEntry.news("island_ship_complete_inv" + template, NewsArgs.island(island.name, island.second_name), NewsArgs.ship(ship.namespace, ship.name));
        }
        return NewsEntry.news("island_ship_complete" + template, NewsArgs.island(island.name, island.second_name), NewsArgs.ship(ship.namespace, ship.name));
    }

    public static NewsEntry teamShipComplete(String team, IslandShipdockUnit ship, double invertChance) {
        int template = TaovMathUtils.randIntInclusive((int)1, (int)3);
        if (Math.random() < invertChance) {
            return NewsEntry.news("team_ship_complete_inv" + template, NewsArgs.team(team), NewsArgs.ship(ship.namespace, ship.name));
        }
        return NewsEntry.news("team_ship_complete" + template, NewsArgs.team(team), NewsArgs.ship(ship.namespace, ship.name));
    }

    public static NewsEntry pacificationStart() {
        return NewsEntry.news("pacification_start");
    }

    public static NewsEntry pacificationSuccess() {
        return NewsEntry.news("pacification_success");
    }

    public static NewsEntry pacificationFail() {
        return NewsEntry.news("pacification_fail");
    }
}
