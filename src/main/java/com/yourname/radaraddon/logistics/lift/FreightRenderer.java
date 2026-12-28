package com.yourname.radaraddon.logistics.lift;

import com.simibubi.create.content.contraptions.render.ContraptionEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class FreightRenderer extends ContraptionEntityRenderer<FreightEntity> {
    private FreightRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
        shadowStrength = 0;
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FreightEntity.type, FreightRenderer::new);
    }
}
