package com.yourname.radaraddon.cannon.giant.client;

import com.yourname.radaraddon.cannon.giant.GiantRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** ROT-2b: the formed gun's renderer and its part models (mod bus, client only). Top-level class. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GiantClientSetup {
    private GiantClientSetup() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(GiantRegistry.CASING_BE.get(), GiantRenderer::new);
    }

    @SubscribeEvent
    public static void models(ModelEvent.RegisterAdditional e) {
        for (ResourceLocation id : GiantRenderer.ALL) e.register(id);
    }
}
