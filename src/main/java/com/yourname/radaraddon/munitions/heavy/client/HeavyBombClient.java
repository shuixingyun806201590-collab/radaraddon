package com.yourname.radaraddon.munitions.heavy.client;

import com.yourname.radaraddon.munitions.heavy.HeavyBombRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HeavyBombClient {
    private HeavyBombClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(HeavyBombRegistry.BOMB.get(), HeavyBombRenderer::new);
        e.registerBlockEntityRenderer(HeavyBombRegistry.RACK_BE.get(), HeavyBombRackRenderer::new);
    }
}
