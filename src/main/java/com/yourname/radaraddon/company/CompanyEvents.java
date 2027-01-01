package com.yourname.radaraddon.company;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.level.ServerLevel;
import com.yourname.radaraddon.company.strike.StrikeHooks;
import com.yourname.radaraddon.company.strike.StrikeOps;
import com.yourname.radaraddon.company.strike.StrikePhotoService;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CompanyEvents {

    private CompanyEvents() {}

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (event.getServer() == null) return;
        // STRIKE-1：照片冲洗每 tick 推进（无任务时立即返回）；异常打日志，不吞
        try {
            StrikePhotoService.tick(event.getServer());
        } catch (RuntimeException e) {
            RadarAddonMod.LOGGER.error("[Strike] photo tick failed", e);
        }
        DailyMissionSpawner.tick(event.getServer().overworld());
        if ((event.getServer().getTickCount() % 20) != 0) {
            com.yourname.radaraddon.company.tech.WorldTechOps.wakeIfDue(event.getServer());
            return;
        }
        try {
            DailyOrders.tick(event.getServer());
        } catch (RuntimeException e) {
            RadarAddonMod.LOGGER.error("Daily order update failed", e);
        }
        try {
            CompanyOps.tickHolds(event.getServer());
        } catch (Throwable ignored) {}
        try {
            StrikeOps.tick(event.getServer());
        } catch (RuntimeException e) {
            RadarAddonMod.LOGGER.error("[Strike] contract tick failed", e);
        }
        try {
            com.yourname.radaraddon.company.tech.WorldTechOps.tick(event.getServer());
        } catch (Throwable ignored) {}
        ServerLevel overworld = event.getServer().overworld();
        if (overworld == null) return;
        if (overworld != null) {
            try {
                CompanySavedData.get(overworld);
            } catch (Throwable ignored) {}
        }
    }

    /** 用户 11-10：有进行中轰炸合同的玩家登录时推一次电台快照，Xaero 地图马上画出目标。 */
    @SubscribeEvent
    public static void onLogin(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp)) return;
        CompanyProfile p = CompanySavedData.get(sp.server).byPlayer(sp.getUUID());
        if (p == null || p.activeMissionId == null && com.yourname.radaraddon.company.strike.StrikeRules.activeStrikes(p.contracts) == 0) return;
        com.yourname.radaraddon.network.CompanyHallActionPacket.sync(sp, false);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        DailyMissionSpawner.stop(event.getServer().overworld());
        StrikePhotoService.clear();
        StrikeHooks.setActive(0);
        com.yourname.radaraddon.campaign.CampaignStrikeFlak.clear();
    }
}
