package com.yourname.radaraddon.para.client;

import com.yourname.radaraddon.para.ParaContent;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PA-1 client MOD bus: the carrier draws nothing (a missing renderer crashes the first frame it is in view - CREW-P1 spike).
 * Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ParaClient {
    private ParaClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(ParaContent.CARRIER, NoopRenderer::new);
    }
}
