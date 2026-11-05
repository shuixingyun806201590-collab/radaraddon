package com.yourname.radaraddon.munitions.kg.client;

import com.yourname.radaraddon.munitions.kg.KgBombRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class KgBombClient {
    private KgBombClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        KgBombRegistry.ENTITIES.values().forEach(t -> e.registerEntityRenderer(t.get(), KgBombRenderer::new));
        KgBombRegistry.COMPACT.values().forEach(t -> e.registerEntityRenderer(t.get(), KgBombRenderer::new));
        KgBombRegistry.FIRE_ENTITIES.values().forEach(t -> e.registerEntityRenderer(t.get(), KgBombRenderer::new));
        KgBombRegistry.CLUSTER_ENTITIES.values().forEach(t -> e.registerEntityRenderer(t.get(), KgBombRenderer::new));
        e.registerBlockEntityRenderer(KgBombRegistry.BAY_BE.get(), KgBayRenderer::new);
    }
}
