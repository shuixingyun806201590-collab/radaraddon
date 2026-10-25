package com.yourname.radaraddon.firecontrol;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FireControlCommands {

    private FireControlCommands() {}

    @SubscribeEvent
    public static void onStart(ServerStartingEvent event) {
        FireControlDiagLog.ensureOpen(event.getServer());
        FireControlDiagLog.info("CTRL", "server starting; " + FireControlDiagLog.statusLine());
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        FireControlDiagLog.info("CTRL", "server stopping");
        FireControlDiagLog.close();
        FireControlWarmStart.clearAll();
    }

}
