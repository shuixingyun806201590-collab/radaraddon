package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.campaign.CampaignSiegeView;
import com.yourname.radaraddon.campaign.CampaignSite;
import com.yourname.radaraddon.campaign.NukeMission;
import com.yourname.radaraddon.campaign.client.CampaignClient;
import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** Read-only dispatches from the same public snapshot as the front HUD. Never a contract UUID. */
record HallFieldOrder(String id, String title, String place, String clock, String coordinates,
                      String objective, String success, String timeout) {
    static List<HallFieldOrder> current() {
        var level = Minecraft.getInstance().level;
        if (level == null) return List.of();
        return fromSnapshot(CampaignClient.state, level.dimension().location().toString(),
                level.getGameTime() - CampaignClient.received);
    }

    static List<HallFieldOrder> fromSnapshot(CompoundTag state, String dimension, long age) {
        // HallSituation freshness window. Treat all campaign clocks as authoritative, especially
        // unloading progress which stops whenever the helicopter leaves its station.
        if (age < 0 || age > 100 || !state.contains("clock") || !dimension.equals(state.getString("dimension")))
            return List.of();
        var out = new ArrayList<HallFieldOrder>();
        for (Tag entry : state.getList("sites", Tag.TAG_COMPOUND)) {
            var site = (CompoundTag)entry;
            if (!site.contains("id") || !site.contains("state") || !site.contains("phase")
                    || site.getInt("state") != CampaignSite.CONTESTED) continue;
            int wave = site.getInt("wave");
            String key = "site/" + site.getInt("id") + "/" + wave + "/";
            String place = "据点 " + site.getInt("id");
            if (site.getInt("phase") == CampaignSite.SIDE) side(out, site, key, place);
            if (site.getInt("phase") == CampaignSite.WAVE) wave(out, site, key, place);
        }
        String alarm = state.getString("airAlarm");
        if (!alarm.isBlank()) {
            // AirDisplay groups all aircraft of one active raid by flight ID.
            for (Tag entry : state.getList("airRaids", Tag.TAG_COMPOUND)) {
                var plane = (CompoundTag)entry;
                if (!alarm.equals(plane.getString("town")) || !plane.contains("id")) continue;
                out.add(new HallFieldOrder("raid/" + plane.getLong("id"), "拦截空袭编队", clean(alarm), "来袭中",
                        position(plane, "p"), "拦截飞向城区的敌军轰炸机",
                        "阻止本次空袭投弹", "未能拦截，城区面临空袭"));
                break;
            }
        }
        var city = state.getCompound("siege");
        int seconds = city.getInt("defenseLeft"); // CounterRaid decrements once per second.
        if (city.contains("town") && seconds > 0 && !city.getBoolean("paused")) {
            String name = clean(city.getString("name")).replace("守城 · ", "");
            if (name.isBlank()) name = "城 " + city.getInt("town");
            String point = "见战役地图";
            for (Tag entry : city.getList("sectors", Tag.TAG_COMPOUND)) {
                var sector = (CompoundTag)entry;
                if (sector.getByte("holder") == SiegeCapture.FOE) continue;
                point = position(sector, "");
                break;
            }
            out.add(new HallFieldOrder("defense/" + city.getInt("town"), "抵御敌军反攻", name,
                    time(seconds), point, "守住至少一个街区，直至倒计时结束",
                    "保住城市，敌军暂停反攻 32 小时", "街区全部落入敌手则城市失守"));
        }
        return List.copyOf(out);
    }

    private static void wave(List<HallFieldOrder> out, CompoundTag site, String key, String place) {
        // Only an inbound contact identifies a real hull. The transport flag also covers queued units.
        if (site.getBoolean("transport")) {
            for (Tag entry : site.getList("inbound", Tag.TAG_COMPOUND)) {
                var unit = (CompoundTag)entry;
                if (unit.getInt("k") != CampaignSiegeView.TRANSPORT) continue;
                long hover = site.getLong("hover"), need = site.getLong("hoverNeed");
                out.add(new HallFieldOrder(key + "lift/" + unit.getLong("u"), "拦截 CH-53 运输机", place,
                        hover > 0 && need > 0 ? ticks(need - hover) : "在途",
                        position(unit, "p"), "在敌军物资托盘落地前击落运输机",
                        site.getBoolean("tEnd") ? "阻断补给，守住本波并按坚守时长分奖" : "阻断本次补给，继续坚守",
                        "托盘落地则据点失守，敌方节点将修复"));
                break;
            }
        }
        long left = site.getLong("emptyLeft");
        if (left > 0 && left <= site.getLong("grace")) {
            out.add(new HallFieldOrder(key + "return", "紧急回防", place, ticks(left), position(site, ""),
                    "立即返回据点范围，保持有人坚守", "保住据点，继续本波防守", "无人回防则据点失守，敌方节点将修复"));
        }
    }

    private static void side(List<HallFieldOrder> out, CompoundTag site, String key, String place) {
        var nk = site.getCompound("nk");
        int phase = nk.getInt("s");
        if (NukeMission.active(phase)) {
            boolean away = phase == NukeMission.AWAY;
            long left = away ? nk.getLong("impact") : NukeMission.timeout(site.getBoolean("fast")) - nk.getLong("t");
            out.add(new HallFieldOrder(key + "nuke", away ? "核弹来袭，立即撤离" : "拦截 JH-17 核弹机",
                    place, away && left <= 0 ? "待确认" : ticks(left),
                    !away && nk.getBoolean("up") ? position(nk, "p") : position(site, ""),
                    away ? "预计落地倒计时，撤出危险区域" : "投弹前拦截，倒计时为敌机撤离上限",
                    "拦截成功，按坚守时长分配 " + NukeMission.POOL + " 券",
                    away ? "核弹引爆则据点失守" : "敌机超时撤离无奖，核弹引爆则据点失守"));
            return;
        }
        long left = site.getLong("sideLeft");
        if (left <= 0) return;
        var targets = site.getList("side", Tag.TAG_COMPOUND);
        int alive = 0;
        String point = "";
        for (Tag entry : targets) {
            var target = (CompoundTag)entry;
            if (!target.getBoolean("alive")) continue;
            if (alive++ == 0) point = position(target, "");
        }
        if (alive == 0) return;
        boolean artillery = site.getInt("sideKind") == CampaignSite.MLRS;
        out.add(new HallFieldOrder(key + "side", artillery ? "摧毁敌军火箭炮营" : "摧毁敌军集结点",
                place, ticks(left), point, "摧毁全部目标，剩余 " + alive + "/" + targets.size() + "，列首个坐标",
                "提前结束支线，避免敌军增派战机",
                site.getInt("failures") == 0 ? "敌空中及轰炸机栏位各增一，轰炸编队增至三架"
                        : "敌方再增加一个空中或轰炸机栏位"));
    }

    private static String clean(String text) {
        return text.indexOf('§') < 0 ? text : text.replaceAll("§.", "");
    }

    private static String position(CompoundTag row, String prefix) {
        if (!row.contains(prefix + "x") || !row.contains(prefix + "z")) return "见战役地图";
        return "X " + Math.round(row.getDouble(prefix + "x")) + "  Z " + Math.round(row.getDouble(prefix + "z"));
    }

    private static String ticks(long ticks) {
        return time((Math.max(0, ticks) + 19) / 20);
    }

    private static String time(long seconds) {
        long minutes = seconds / 60;
        return (minutes < 10 ? "0" : "") + minutes + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }
}
