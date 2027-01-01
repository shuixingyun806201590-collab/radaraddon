package com.yourname.radaraddon.company;

import com.yourname.radaraddon.network.CompanyHallActionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

public final class DailyOrders {
    private DailyOrders() {}

    private static DailyMission issue(CompanyProfile p, ServerPlayer player, DailyMissionKind kind) {
        return DailyScript.of(kind).offer(p,player,kind);
    }

    static void update(ServerPlayer player, CompanyProfile p) {
        long now = player.server.overworld().getGameTime();
        if (DailyBoard.refresh(p, now, k -> issue(p, player, k))) {
            p.offers.clear();
            CompanySavedData.get(player.server).setDirty();
        }
    }

    public static String accept(ServerPlayer player, UUID id) {
        CompanySavedData data = CompanySavedData.get(player.server);
        CompanyProfile p = data.byPlayer(player.getUUID());
        if (p == null || !p.isFounder(player.getUUID())) return "请先打开任务板";
        update(player, p);
        if (player.serverLevel()!=player.server.overworld()) return "请在主世界签发行动";
        var row=DailyBoard.find(p,id);
        if (row==null || row.closed || p.activeMissionId!=null) return "任务已锁定或过期";
        for (var b:data.ledgers.values()) if (b.conflicts(row.x,row.z)) return "区域仍有其他行动或残骸，请选择其他目标";
        if (row.kind==DailyMissionKind.CITY_BOMBING && (row.strike==null ||
                !com.yourname.radaraddon.company.strike.DailyStrike.valid(player.server.overworld(),row.strike.target)))
            return "该目标区当前不再满足建筑密度要求，请选择其他行动";
        if (!DailyBoard.accept(p, id, player.server.overworld().getGameTime())) return "任务已锁定或过期";
        DailyMissionSpawner.start(player.server.overworld(), DailyBoard.active(p));
        data.setDirty();
        return "已签发 · " + DailyBoard.active(p).kind.title();
    }

    static String finish(ServerPlayer player, CompanyProfile p, UUID id, boolean pay) {
        if (!p.isFounder(player.getUUID()) || !DailyBoard.finish(p, id, pay, player.server.overworld().getGameTime(),
                k -> issue(p, player, k))) return "当前任务尚未达标";
        DailyMissionSpawner.retire(player.server.overworld(), id);
        CompanySavedData.get(player.server).setDirty();
        return pay ? "任务结算完成，奖金和研发点已入账" : "行动终止，声望减一";
    }

    public static void acknowledge(ServerPlayer player, UUID id, int day, boolean flip, boolean vehicle) {
        var data = CompanySavedData.get(player.server);
        var p = data.byPlayer(player.getUUID());
        if (p == null || !p.isFounder(player.getUUID())) return;
        if (flip) {
            if (day != p.missionBoardDay || !p.pendingFlipAnim) return;
            p.pendingFlipAnim = false;
        } else {
            var m = DailyBoard.active(p);
            if (m == null || !m.id.equals(id)) return;
            if (vehicle) m.vehicleCueShown = true;
            else m.firstCueShown = true;
        }
        data.setDirty();
    }

    public static boolean photo(MinecraftServer server, com.yourname.radaraddon.company.strike.StrikePhotoJob job) {
        var data=CompanySavedData.get(server);
        var p=data.byId(job.companyId);
        var m=p==null ? null : DailyBoard.active(p);
        if (m==null || !job.contractId.equals(m.id) || m.strike==null) return false;
        m.strike.photo = job.packed == null ? new byte[0] : job.packed;
        m.strike.photoState = job.packed == null ? 2 : 1;
        data.setDirty();
        var sp=server.getPlayerList().getPlayer(p.founderId);
        if (sp!=null) CompanyHallActionPacket.sync(sp,true);
        return true;
    }

    static void tick(MinecraftServer server) {
        var data = CompanySavedData.get(server);
        long now = server.overworld().getGameTime();
        for (var p : data.companies.values()) {
            if (p.founderId == null) continue;
            var sp = server.getPlayerList().getPlayer(p.founderId);
            DailyMission m = DailyBoard.active(p);
            if (m != null && !m.complete && (now >= m.deadline || DailyMissionSpawner.failed(data, m))) {
                if (sp == null) {
                    DailyMissionSpawner.retire(server.overworld(), m.id);
                    m.closed = true;
                    p.activeMissionId = null;
                    p.tradeRep = Math.max(0, p.tradeRep - 1);
                    data.setDirty();
                } else {
                    finish(sp, p, m.id, false);
                    sp.displayClientMessage(net.minecraft.network.chat.Component.literal("行动结束 · 未达成目标，声望减一"), false);
                    CompanyHallActionPacket.sync(sp, false);
                }
            } else if (sp != null && m == null && p.missionBoardDay < now / DailyBoard.DAY) update(sp, p);
        }
    }
}
