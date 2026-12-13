package com.yourname.radaraddon.ai.ground.debris.client;

import com.yourname.radaraddon.ai.ground.debris.ThrownTurretContent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client-only registration. Dedicated servers never load the renderer or its virtual render worlds. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class ThrownTurretClient {
    private ThrownTurretClient(){}
    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event){
        if(ThrownTurretContent.TURRET!=null)event.registerEntityRenderer(ThrownTurretContent.TURRET,ThrownTurretRenderer::new);
    }
}
