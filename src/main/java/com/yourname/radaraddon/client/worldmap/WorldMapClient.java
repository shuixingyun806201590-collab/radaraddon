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

    private WorldMapClient() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (mc.getConnection() == null) return;
        try {
            WorldMapEngine.INSTANCE.tick(mc);
        } catch (Throwable ignored) {
        }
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
        try {
            WorldMapEngine.INSTANCE.onLogout();
            WorldMapShips.clear();
            WorldMapContraptions.clear();
            WorldMapWingmen.clear();
            WorldMapSaClient.clear();
        } catch (Throwable ignored) {
        }
    }
}
