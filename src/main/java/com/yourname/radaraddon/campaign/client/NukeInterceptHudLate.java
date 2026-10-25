package com.yourname.radaraddon.campaign.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Forge-bus listener: the nuke-intercept HUD when a full-screen view cancelled the overlay layer (EO pod, periscope), as CampaignKillHudLate. Top-level class. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class NukeInterceptHudLate {
    private NukeInterceptHudLate() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterGui(RenderGuiEvent.Post e) {
        NukeInterceptHud.late(e.getGuiGraphics(), e.getWindow().getGuiScaledWidth(), e.getWindow().getGuiScaledHeight());
    }
}
