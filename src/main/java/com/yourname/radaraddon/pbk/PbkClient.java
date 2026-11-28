package com.yourname.radaraddon.pbk;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class PbkClient {
    private PbkClient(){}
    @SubscribeEvent public static void setup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e){
        e.enqueueWork(()->net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(PbkContent.RACK,net.minecraft.client.renderer.RenderType.cutout()));
    }
    @SubscribeEvent public static void entities(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(PbkContent.BOMB_ENTITY,PbkRenderer::new);
        e.registerEntityRenderer(PbkContent.JSOW_ENTITY, PbkRenderer::new);
        e.registerEntityRenderer(PbkContent.SUB_ENTITY,PbkRenderer::new);
    }
    @SubscribeEvent public static void models(ModelEvent.RegisterAdditional e){
        e.register(PbkContent.id("custom/pbk500"));e.register(PbkContent.id("custom/spbe_k"));
        e.register(PbkContent.id("custom/pbk_core"));
        e.register(PbkContent.id("custom/agm154a_open"));
        for(int i=0;i<4;i++)e.register(PbkContent.id("custom/pbk_panel_"+i));
    }
    @SubscribeEvent public static void particles(RegisterParticleProvidersEvent e){
        e.registerSpriteSet(PbkContent.BURST,s->new PbkParticleProvider(s,false));
        e.registerSpriteSet(PbkContent.SMOKE,s->new PbkParticleProvider(s,true));
    }
}
