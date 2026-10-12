package com.yourname.radaraddon.company;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CompanyEvents {

    private CompanyEvents() {}

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (event.getServer() == null) return;
        if ((event.getServer().getTickCount() % 20) != 0) return;
        try {
            CompanyOps.tickHolds(event.getServer());
        } catch (Throwable ignored) {}
        try {
            com.yourname.radaraddon.company.tech.WorldTechOps.tick(event.getServer());
        } catch (Throwable ignored) {}
        ServerLevel overworld = event.getServer().overworld();
        if (overworld != null) {
            try {
                CompanySavedData.get(overworld);
            } catch (Throwable ignored) {}
        }
    }
}
