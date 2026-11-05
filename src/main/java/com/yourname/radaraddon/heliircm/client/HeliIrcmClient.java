package com.yourname.radaraddon.heliircm.client;

import com.yourname.radaraddon.heliircm.HeliIrcmRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HeliIrcmClient {
    private HeliIrcmClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(HeliIrcmRegistry.POD_BE.get(), HeliIrcmPodRenderer::new);
    }
}
