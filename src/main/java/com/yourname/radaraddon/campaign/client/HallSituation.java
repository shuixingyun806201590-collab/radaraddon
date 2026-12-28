package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.CampaignSite;
import com.yourname.radaraddon.campaign.DispatchDay;
import com.yourname.radaraddon.campaign.NukeMission;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** One public, read-only situation for the desk and the operation map.
 * Alerts remain live between daily reconnaissance reports. */
public record HallSituation(String text, int alert, long bulletin, String marker, int town,
                            BlockPos focus, BlockPos depot) {
    private static long lastMinute = -1;
    private static final HallSituation EMPTY = new HallSituation("", 0, 0, "", -1, null, null);
    private static WeakReference<CompoundTag> source = new WeakReference<>(null);
    private static HallSituation latest = EMPTY;
    private static WeakReference<ClientPacketListener> reader = new WeakReference<>(null);
    private static long readBulletin;

    public boolean shortage() { return depot != null; }

    /** A new screen does not mean new mail. A reconnect starts a separate session. */
    public boolean unread() {
        return bulletin > 0 && (readBulletin != bulletin || reader.get() != Minecraft.getInstance().getConnection());
    }

    public void markRead() {
        if (bulletin <= 0) return;
        reader = new WeakReference<>(Minecraft.getInstance().getConnection());
        readBulletin = bulletin;
    }

    public static HallSituation current() {
        var level = Minecraft.getInstance().level;
        if (level == null) return EMPTY;
        CompoundTag state = CampaignClient.state;
        long age = level.getGameTime() - CampaignClient.received;
        if (!fresh(state, level.dimension().location().toString(), age)) return EMPTY;
        // CampaignClient replaces state after applying a delta. Avoid rescanning every frame.
        long dayTime = level.getDayTime();
        long minute = Math.floorDiv(dayTime, 1200);
        if (source.get() != state || minute != lastMinute) {
            latest = read(state, dayTime);
            lastMinute = minute;
            source = new WeakReference<>(state);
        }
        return latest;
    }

    static boolean fresh(CompoundTag state, String dimension, long age) {
        return age >= 0 && age <= 100 && state.contains("clock") && dimension.equals(state.getString("dimension"));
    }

    private static BlockPos position(CompoundTag row, String prefix) {
        return BlockPos.containing(row.getDouble(prefix + "x"), 0, row.getDouble(prefix + "z"));
    }

    private static BlockPos supplyBreak(CompoundTag state) {
        // Delivered, retired and destroyed convoys can all show zero survivors.
        // Only an explicitly disabled engineer depot confirms loss of this supply source.
        for (Tag tag : state.getList("nodes", Tag.TAG_COMPOUND)) {
            var node = (CompoundTag) tag;
            if ("DEPOT".equals(node.getString("type")) && node.getBoolean("off")) return position(node, "");
        }
        return null;
    }

    static HallSituation read(CompoundTag state) {
        return read(state, state.getLong("clock"));
    }

    static HallSituation read(CompoundTag state, long dayTime) {
        long bulletin = DispatchDay.of(dayTime);
        BlockPos depot = supplyBreak(state);
        String alarm = state.getString("airAlarm");
        if (!alarm.isBlank()) {
            for (Tag tag : state.getList("airRaids", Tag.TAG_COMPOUND)) {
                var plane = (CompoundTag) tag;
                if (alarm.equals(plane.getString("town"))) {
                    return new HallSituation(alarm + " 拉响空袭警报，先找掩护！", 2, bulletin,
                            "空袭", -1, position(plane, "p"), depot);
                }
            }
        }
        var siege = state.getCompound("siege");
        if (siege.contains("town") && !siege.getBoolean("paused")) {
            boolean defend = siege.contains("defenseLeft");
            var sectors = siege.getList("sectors", Tag.TAG_COMPOUND);
            String progress = defend ? "还要坚守 " + siege.getInt("defenseLeft") + " 秒"
                    : "已控制 " + siege.getInt("held") + "/" + sectors.size() + " 个街区";
            return new HallSituation(siege.getString("name") + "，" + progress + "。", defend ? 2 : 1,
                    bulletin, defend ? "守城" : "攻城", siege.getInt("town"),
                    sectors.isEmpty() ? null : position(sectors.getCompound(0), ""), depot);
        }
        for (Tag tag : state.getList("sites", Tag.TAG_COMPOUND)) {
            var site = (CompoundTag) tag;
            if (site.getInt("state") != CampaignSite.CONTESTED || site.getInt("phase") == CampaignSite.REPAIR) continue;
            int nuclear = site.getCompound("nk").getInt("s");
            long empty = site.getLong("emptyLeft");
            boolean urgent = nuclear >= NukeMission.INBOUND && nuclear <= NukeMission.AWAY
                    || site.getLong("hover") > 0 || site.contains("emptyLeft") && empty >= 0 && empty <= 1200;
            String action = nuclear == NukeMission.AWAY ? "核弹已投下，立刻撤离！"
                    : nuclear >= NukeMission.INBOUND && nuclear < NukeMission.AWAY ? "核弹机来袭，请尽快拦截！"
                    : site.getLong("hover") > 0 ? "敌机正在卸货，快拦住它！"
                    : urgent ? "守军已离开，尽快回防！"
                    : site.getInt("phase") == CampaignSite.SIDE ? "波间任务已经开始。"
                    : "正守第 " + site.getInt("wave") + " 波，留意运输机。";
            return new HallSituation("据点 " + site.getInt("id") + " " + action, urgent ? 2 : 1,
                    bulletin, "据点 " + site.getInt("id"), -1, position(site, ""), depot);
        }
        if (depot != null) {
            return new HallSituation("敌方工兵补给点已停摆，这里暂时派不出增援。", 1,
                    bulletin, "", -1, null, depot);
        }
        for (Tag tag : state.getList("convoys", Tag.TAG_COMPOUND)) {
            var convoy = (CompoundTag) tag;
            if (convoy.getInt("alive") > 0) {
                return new HallSituation("发现敌方车队，还有 " + convoy.getInt("alive") + " 辆，位置已标在图上。",
                        1, bulletin, "车队", -1, position(convoy, ""), null);
            }
        }
        long minutes = (DispatchDay.secondsLeft(dayTime) + 59) / 60;
        return new HallSituation("前线侦察中，距下轮快报还有 " + minutes + " 分钟。", 0, bulletin, "", -1, null, null);
    }
}
