package com.yourname.radaraddon.cannon.lance.client;

import com.yourname.radaraddon.cannon.lance.LanceRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** LANCE-2：注册光矛 BER 与可动件/叠层附加模型（mod 总线，仅客户端）。 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LanceClientSetup {
    private LanceClientSetup() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(LanceRegistry.BE.get(), LanceModuleRenderer::new);
    }

    @SubscribeEvent
    public static void models(ModelEvent.RegisterAdditional e) {
        for (ResourceLocation id : LanceModuleRenderer.ALL) e.register(id);
    }
}
