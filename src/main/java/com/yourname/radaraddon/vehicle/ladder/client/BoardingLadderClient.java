package com.yourname.radaraddon.vehicle.ladder.client;

import com.yourname.radaraddon.vehicle.ladder.BoardingLadderRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Boarding ladder (BL-1) client registration. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BoardingLadderClient {
    private BoardingLadderClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(BoardingLadderRegistry.LADDER.get(), BoardingLadderRenderer::new);
    }
}
