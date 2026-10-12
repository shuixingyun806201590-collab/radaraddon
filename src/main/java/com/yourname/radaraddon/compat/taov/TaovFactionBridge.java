package com.yourname.radaraddon.compat.taov;

import com.verr1.taov.foundation.data.TaovTeamTechStorage;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.foundation.data.islands.IslandCargo;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.foundation.type.world.IslandStatus;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovTeamUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 只读 TAOV 岛 / 势力 / 好感。签名不把 TAOV 类型泄漏给 GUI。
 */
public final class TaovFactionBridge {

    public static final int CONTACT_RANGE = 8000;
    public static final int ISLAND_RANGE = 256;
    public static final int AFFECT_RANGE = 2500;

    public record Contact(
            long islandKey,
            long factionId,
            String name,
            String factionName,
            String ethics,
            String status,
            int x, int z,
            int dist,
            int level,
            double friendliness,
            boolean ally,
            boolean metro,
            boolean war,
            double food,
            double luxury,
            double steel,
            double parts,
            double bm
    ) {}

    private TaovFactionBridge() {}

    public static boolean available() {
        try {
            return ModList.get() != null && ModList.get().isLoaded("taov_core");
        } catch (Throwable t) {
            return false;
        }
    }

    public static String teamKey(ServerPlayer player) {
        if (player == null || !available()) return "";
        try {
            return TaovTeamUtils.getPlayerDataKey(player);
        } catch (Throwable t) {
            return player.getUUID().toString();
        }
    }

    /** TAOV 队内研发点（单人无队则用玩家 UUID 槽）。 */
    public static int researchPoints(ServerPlayer player) {
        if (player == null || !available() || !(player.level() instanceof ServerLevel sl)) return 0;
        try {
            TaovTeamTechTreeData data = TaovTeamTechStorage.get(sl).getOrCreate(teamKey(player));
            return Math.max(0, data.research_points);
        } catch (Throwable t) {
            return 0;
        }
    }

    public static boolean giveResearchPoints(ServerPlayer player, int amount) {
        if (amount <= 0) return true;
        if (player == null || !available() || !(player.level() instanceof ServerLevel sl)) return false;
        try {
            TaovTeamTechStorage storage = TaovTeamTechStorage.get(sl);
            TaovTeamTechTreeData data = storage.getOrCreate(teamKey(player));
            data.research_points += amount;
            storage.setDirty();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean takeResearchPoints(ServerPlayer player, int amount) {
        if (amount <= 0) return true;
        if (player == null || !available() || !(player.level() instanceof ServerLevel sl)) return false;
        try {
            TaovTeamTechStorage storage = TaovTeamTechStorage.get(sl);
            TaovTeamTechTreeData data = storage.getOrCreate(teamKey(player));
            if (data.research_points < amount) return false;
            data.research_points -= amount;
            storage.setDirty();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static List<Contact> listContacts(ServerPlayer player, int range) {
        List<Contact> out = new ArrayList<>();
        if (player == null || !available() || !(player.level() instanceof ServerLevel sl)) return out;
        try {
            BlockPos here = player.blockPosition();
            List<TaovIslandStatsData> islands = TaovIslandUtils.getIslandInRange(sl, here, range);
            String pk = teamKey(player);
            for (TaovIslandStatsData island : islands) {
                Contact c = of(sl, island, pk, here);
                if (c != null) out.add(c);
            }
            out.sort(Comparator.comparingInt(Contact::dist));
            if (out.size() > 24) {
                return new ArrayList<>(out.subList(0, 24));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static Contact contactOf(ServerLevel sl, ServerPlayer player, long islandKey) {
        if (!available() || sl == null) return null;
        try {
            TaovIslandStatsData island = TaovIslandStatsStorage.get(sl).get(islandKey);
            if (island == null) return null;
            String pk = teamKey(player);
            return of(sl, island, pk, player == null ? BlockPos.ZERO : player.blockPosition());
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean isNearIsland(ServerPlayer player, long islandKey, double range) {
        if (player == null || !available()) return false;
        try {
            BlockPos core = BlockPos.of(islandKey);
            TaovIslandStatsData island = TaovIslandStatsStorage.get(player.serverLevel()).get(islandKey);
            if (island != null && island.pos != null) core = island.pos;
            double dx = player.getX() - (core.getX() + 0.5);
            double dz = player.getZ() - (core.getZ() + 0.5);
            return dx * dx + dz * dz <= range * range;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean islandFactionStill(ServerLevel sl, long islandKey, long factionId) {
        if (!available() || sl == null) return false;
        try {
            TaovIslandStatsData island = TaovIslandStatsStorage.get(sl).get(islandKey);
            return island != null && island.faction == factionId;
        } catch (Throwable t) {
            return false;
        }
    }

    public static int chebyshevIslands(long a, long b) {
        BlockPos pa = BlockPos.of(a);
        BlockPos pb = BlockPos.of(b);
        return Math.max(Math.abs(pa.getX() - pb.getX()), Math.abs(pa.getZ() - pb.getZ()));
    }

    public static void bumpFriendliness(ServerLevel sl, ServerPlayer player, long islandKey, double delta) {
        if (!available() || sl == null || player == null || delta == 0) return;
        try {
            TaovIslandStatsData island = TaovIslandStatsStorage.get(sl).get(islandKey);
            if (island == null) return;
            TaovFactionData fac = TaovFactionStorage.get(sl).get(island.faction);
            if (fac == null) return;
            String pk = teamKey(player);
            IslandPlayerRelationData rel = TaovIslandUtils.getFactionPlayerRelation(fac, pk);
            rel.friendliness = Math.max(0.0, Math.min(1.0, rel.friendliness + delta));
            TaovFactionStorage.get(sl).put(island.faction, fac);
        } catch (Throwable ignored) {}
    }

    public static String pickCargoId(Contact c) {
        if (c == null) return "taov_core:food_trade_stock";
        double best = c.food();
        String id = "taov_core:food_trade_stock";
        if (c.luxury() > best) { best = c.luxury(); id = "taov_core:luxury_trade_stock"; }
        if (c.bm() > best) { best = c.bm(); id = "taov_core:building_material_trade_stock"; }
        if (c.steel() > best) { best = c.steel(); id = "taov_core:ship_steel_trade_stock"; }
        if (c.parts() > best) { id = "taov_core:mechanical_parts_trade_stock"; }
        if (best < 4 && c.luxury() >= 0) {
            // 岛货都薄时改奢货，让跑商有东西可运
            return "taov_core:wine_trade_stock";
        }
        return id;
    }

    private static Contact of(ServerLevel sl, TaovIslandStatsData island, String pk, BlockPos from) {
        if (island == null) return null;
        BlockPos core = island.pos == null ? BlockPos.ZERO : island.pos;
        long key = island.pos == null ? 0L : island.pos.asLong();
        if (key == 0L) return null;
        int dist = Math.max(Math.abs(core.getX() - from.getX()), Math.abs(core.getZ() - from.getZ()));
        TaovFactionData fac = null;
        try {
            fac = TaovFactionStorage.get(sl).get(island.faction);
        } catch (Throwable ignored) {}
        String fname = fac == null ? "" : nz(fac.name1) + (nz(fac.name2).isBlank() ? "" : " " + fac.name2);
        String ethics = fac == null || fac.factionPreference == null ? "NOTHING" : fac.factionPreference.name();
        IslandPlayerRelationData rel = null;
        try {
            if (fac != null && pk != null && !pk.isBlank()) {
                rel = TaovIslandUtils.getFactionPlayerRelation(fac, pk);
            }
        } catch (Throwable ignored) {}
        String status = rel == null || rel.status == null ? IslandStatus.NORMAL.name() : rel.status.name();
        boolean war = IslandStatus.CONFLICT.name().equals(status);
        IslandCargo cargo = island.cargo;
        int level = island.properties == null ? 1 : Math.max(1, island.properties.islandLevel);
        return new Contact(
                key,
                island.faction,
                display(island),
                fname.isBlank() ? display(island) : fname,
                ethics,
                status,
                core.getX(), core.getZ(),
                dist,
                level,
                rel == null ? 0.5 : rel.friendliness,
                rel != null && rel.isAlly,
                rel != null && rel.isMetropolitan,
                war,
                cargo == null ? 0 : islandFood(island),
                cargo == null ? 0 : cargo.luxury,
                cargo == null ? 0 : cargo.ship_steel,
                cargo == null ? 0 : cargo.mechanical_parts,
                cargo == null ? 0 : cargo.buildingMaterial
        );
    }

    private static double islandFood(TaovIslandStatsData island) {
        return island.properties == null ? 0 : island.properties.food;
    }

    private static String display(TaovIslandStatsData island) {
        String n = nz(island.name);
        if (!n.isBlank()) {
            String s = nz(island.second_name);
            return s.isBlank() ? n : n + " " + s;
        }
        String st = nz(island.islandStructure);
        return st.isBlank() ? ("岛 " + (island.pos == null ? "?" : island.pos.asLong())) : st;
    }

    public static String ethicsZh(String ethics) {
        if (ethics == null) return "—";
        return switch (ethics) {
            case "PACIFISM" -> "和平";
            case "MARTIAL" -> "尚武";
            case "COMMERCIAL" -> "重商";
            case "TECHNICAL" -> "技术";
            case "ADVENTUROUS" -> "冒险";
            case "INDUSTRIAL" -> "工业";
            case "IMPERIAL" -> "帝国";
            case "RAIDER" -> "掠夺";
            default -> "中立";
        };
    }

    public static String statusZh(String status) {
        if (status == null) return "正常";
        return switch (status) {
            case "CONFLICT" -> "交战";
            case "RECONCILING" -> "和解";
            case "CONDEMN" -> "谴责";
            default -> "正常";
        };
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
