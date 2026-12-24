package com.yourname.radaraddon.campaign.soldier.client;

import com.yourname.radaraddon.campaign.soldier.SoldierContent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** PL-016 S8: client registration of the soldier's renderer. Top-level, client only. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SoldierClient {
    private SoldierClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        if (SoldierContent.SOLDIER == null) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[Siege] soldier entity type not registered: no soldier renderer");
            return;
        }
        e.registerEntityRenderer(SoldierContent.SOLDIER, SiegeSoldierRenderer::new);
        if (SoldierContent.CLOUD != null) e.registerEntityRenderer(SoldierContent.CLOUD, SoldierSmokeRenderer::new);
        if (SoldierContent.GRENADE != null) e.registerEntityRenderer(SoldierContent.GRENADE,
                SoldierGrenadeFlightRenderer::new);
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Siege] soldier renderer registered for {}", SoldierContent.ID);
        // SOLDIER-4D2a: the player's soldiers draw the same way (plus a friend mark)
        if (SoldierContent.FRIENDLY != null) e.registerEntityRenderer(SoldierContent.FRIENDLY, SiegeSoldierRenderer::new);
    }
}

