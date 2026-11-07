package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.KeyBindings;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class WorldMapClient {
    private static long lastFailure;

    private WorldMapClient() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            WorldMapEngine.INSTANCE.tick(mc);
        } catch (RuntimeException | LinkageError failure) {
            report(failure);
        }
        if (mc.level == null || mc.player == null || mc.getConnection() == null) return;
        while (KeyBindings.WORLD_MAP.consumeClick()) {
            if (mc.screen instanceof com.yourname.radaraddon.client.screen.WorldMapScreen map) {
                map.onClose();
            } else if (mc.screen == null) {
                com.yourname.radaraddon.network.RadarAddonNetwork.INSTANCE.sendToServer(
                        new com.yourname.radaraddon.network.OpsMapActionPacket(
                                com.yourname.radaraddon.network.OpsMapActionPacket.Action.OPEN, 0));
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        GpsClientWorldKey.logout(event.getConnection());
        try {
            WorldMapEngine.INSTANCE.onLogout();
            WorldMapShips.clear();
            WorldMapContraptions.clear();
            WorldMapWingmen.clear();
            WorldMapSaClient.clear();
        } catch (RuntimeException | LinkageError failure) {
            report(failure);
        }
    }

    @SubscribeEvent public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if(event.phase==TickEvent.Phase.START)WorldMapTile.beginFrame();
    }
    @SubscribeEvent public static void onApplicationClose(net.minecraftforge.event.GameShuttingDownEvent event) {
        try {
            if(!WorldMapEngine.INSTANCE.finishSaving(3000))
                RadarAddonMod.LOGGER.warn("[GPS] Shutdown save deadline reached; some recent map samples may not be on disk");
        } catch(RuntimeException|LinkageError failure){report(failure);}
    }
    private static void report(Throwable failure) {
        WorldMapEngine.INSTANCE.reportFailure();
        long now=System.nanoTime();
        if(lastFailure==0||now-lastFailure>30_000_000_000L){lastFailure=now;RadarAddonMod.LOGGER.warn("[GPS] Map update failed; cached data retained",failure);}
    }
}
