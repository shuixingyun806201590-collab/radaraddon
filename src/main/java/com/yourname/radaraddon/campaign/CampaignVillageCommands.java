package com.yourname.radaraddon.campaign;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * /campaign villages (OP): where the node building groups (CampaignVillages) are, nearest first, with build progress.
 * User 10-31: "路网生成的城镇在哪里？能用指令找到吗". Read-only; top-level class.
 */
final class CampaignVillageCommands {
    private CampaignVillageCommands() {}

    static final int LIST = 8;

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("villages").requires(s -> s.hasPermission(2)).executes(c -> list(c.getSource()));
    }

    private static int list(CommandSourceStack s) {
        ServerLevel l = s.getServer().overworld();
        CampaignVillageData data = CampaignVillageData.get(l);
        CampaignSavedData d = CampaignSavedData.get(l);
        ServerPlayer p = s.getPlayer();
        double px = p != null && p.level() == l ? p.getX() : 0, pz = p != null && p.level() == l ? p.getZ() : 0;
        List<CampaignVillageSite> sites = new ArrayList<>();
        for (CampaignVillageSite site : data.sites.values()) if (site.slot < 99) sites.add(site); // 99 = superseded by a newer site at that node
        if (sites.isEmpty()) {
            s.sendSuccess(() -> Component.literal("还没有节点建筑群或沿路聚落（战役未启用、节点未摆好，或附近区块从未加载过——建筑群只在已加载区块施工）"), false);
            return 1;
        }
        sites.sort((a, b) -> Double.compare(dist2(a, px, pz), dist2(b, px, pz)));
        int done = 0;
        for (CampaignVillageSite site : sites) if (site.compacted) done++;
        int total = sites.size(), finished = done;
        s.sendSuccess(() -> Component.literal("节点建筑群及沿路聚落 " + total + " 处（已建完 " + finished + "）" + (p != null ? "，按离你远近：" : "：")), false);
        for (int i = 0; i < Math.min(LIST, sites.size()); i++) {
            CampaignVillageSite site = sites.get(i);
            BlockPos at = centre(site);
            CampaignNode n = d.nodes.get(site.node);
            String where = at.getX() + " " + at.getY() + " " + at.getZ();
            String rel = p == null ? "" : "  " + bearing(at.getX() - px, at.getZ() - pz) + " " + Math.round(Math.sqrt(dist2(site, px, pz))) + " 格";
            String state = site.compacted ? "已建完" : site.writes.isEmpty() ? (site.clusterChosen ? "选址完成，等施工" : "选址中（等附近区块加载/等路）")
                    : "施工中 " + site.cursor + "/" + site.writes.size();
            String label = site.node == RoadsideSettlements.NODE ? site.type :
                    "节点 " + site.node + "（" + site.type + (n != null && n.disabled ? "，已失陷" : "") + "）";
            String line = label + " " + where + rel + "  " + state;
            s.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }

    static BlockPos centre(CampaignVillageSite site) {
        BlockPos anchor = BlockPos.of(site.anchor);
        return site.clusterChosen ? new BlockPos(site.clusterX, anchor.getY(), site.clusterZ) : anchor;
    }

    static double dist2(CampaignVillageSite site, double px, double pz) {
        BlockPos c = centre(site);
        double dx = c.getX() - px, dz = c.getZ() - pz;
        return dx * dx + dz * dz;
    }

    /** Eight-way compass bearing (north = -Z). */
    static String bearing(double dx, double dz) {
        String[] names = {"北", "东北", "东", "东南", "南", "西南", "西", "西北"};
        double deg = Math.toDegrees(Math.atan2(dx, -dz));
        return names[(int) Math.floorMod(Math.round(deg / 45.0), 8)];
    }
}
