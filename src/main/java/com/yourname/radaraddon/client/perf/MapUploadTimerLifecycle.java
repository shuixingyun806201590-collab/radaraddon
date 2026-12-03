package com.yourname.radaraddon.client.perf;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class MapUploadTimerLifecycle {
    private MapUploadTimerLifecycle() {}
    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { MapUploadTimer.releaseAll(); }
}
