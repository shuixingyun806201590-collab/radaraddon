package com.yourname.radaraddon.linecharge.client;

import com.yourname.radaraddon.linecharge.LineChargeRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class LineChargeClient {
    private LineChargeClient(){}
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e){
        e.registerBlockEntityRenderer(LineChargeRegistry.LAUNCHER_BE.get(),LineChargeLauncherRenderer::new);
    }
    @SubscribeEvent public static void reload(EntityRenderersEvent.AddLayers e){Ur77Model.reset();}
}
