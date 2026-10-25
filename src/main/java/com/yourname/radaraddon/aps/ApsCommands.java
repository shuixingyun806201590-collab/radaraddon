package com.yourname.radaraddon.aps;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ApsCommands {

    private ApsCommands() {}

    @SubscribeEvent
    public static void onStart(ServerStartingEvent event) {
        ApsDiagLog.ensureOpen(event.getServer());
        ApsDiagLog.info("CTRL", "server starting; " + ApsDiagLog.statusLine());
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        ApsDiagLog.info("CTRL", "server stopping");
        ApsDiagLog.close();
    }

}
