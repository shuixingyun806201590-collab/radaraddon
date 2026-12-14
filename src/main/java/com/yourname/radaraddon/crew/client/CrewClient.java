package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.CrewContent;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * CREW-P1 client MOD bus: the seat entity draws nothing (the seat block has its own model); the crew member has its own model (layer registered here). Without a registered renderer the
 * client crashes the first frame a seat entity is in view (NPE in EntityRenderDispatcher.shouldRender; container real-VS spike,
 * 11-17). Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CrewClient {
    private CrewClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(CrewContent.SEAT_ENTITY, NoopRenderer::new);
        e.registerEntityRenderer(CrewContent.DECK, NoopRenderer::new);
        e.registerEntityRenderer(CrewContent.CREW_MEMBER, CrewMemberRenderer::new);
        e.registerBlockEntityRenderer(CrewContent.AUTOLOADER_BE, CrewAutoloaderRenderer::new);   // CREW-L1
    }

    /** CREW-L1: ART-AL1's carousel part models, each only when its file is there (else the renderer draws boxes). */
    @SubscribeEvent
    public static void models(net.minecraftforge.client.event.ModelEvent.RegisterAdditional e) {
        net.minecraft.server.packs.resources.ResourceManager rm = net.minecraft.client.Minecraft.getInstance().getResourceManager();
        for (String p : CrewAutoloaderRenderer.PARTS) {
            net.minecraft.resources.ResourceLocation m = CrewAutoloaderRenderer.part(p);
            if (rm.getResource(new net.minecraft.resources.ResourceLocation(m.getNamespace(), "models/" + m.getPath() + ".json")).isPresent()) e.register(m);
        }
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.RegisterLayerDefinitions e) {
        e.registerLayerDefinition(CrewMemberModel.LAYER, CrewMemberModel::createLayer);
        e.registerLayerDefinition(CrewMemberModel.VILLAGER_HEAD, CrewMemberModel::createVillagerHead);
    }
}
