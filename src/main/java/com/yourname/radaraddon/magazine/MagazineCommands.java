package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Opens / closes the magazine diagnostic log with the server (off by default: MagazineDiagLog.enabled). The /maglog command was
 * removed in the 10-25 cleanup.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MagazineCommands {

    private MagazineCommands() {}

    @SubscribeEvent
    public static void onStart(ServerStartingEvent event) {
        MagazineDiagLog.ensureOpen(event.getServer());
        MagazineDiagLog.info("CTRL", "server starting; " + MagazineDiagLog.statusLine());
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        MagazineDiagLog.info("CTRL", "server stopping");
        MagazineDiagLog.close();
    }
}
