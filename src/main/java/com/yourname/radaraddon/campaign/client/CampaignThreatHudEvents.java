package com.yourname.radaraddon.campaign.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Mod-bus overlay registration for the node threat HUD. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CampaignThreatHudEvents {
    private CampaignThreatHudEvents() {}

    @SubscribeEvent
    public static void reload(RegisterClientReloadListenersEvent e) {
        e.registerReloadListener((ResourceManagerReloadListener) resources -> RenderSystem.recordRenderCall(SiegeHud::clearRings));
    }

    @SubscribeEvent
    public static void overlays(RegisterGuiOverlaysEvent e) {
        e.registerAboveAll("campaign_threat", new CampaignThreatOverlay());
        e.registerAboveAll("campaign_front", (gui, g, partial, w, h) -> CampaignFrontHud.render(g, w, h));
        e.registerAboveAll("campaign_contest", (gui, g, partial, w, h) -> ContestHud.render(g, w, h));
        e.registerAboveAll("campaign_siege", (gui, g, partial, w, h) -> SiegeHud.render(g, w, h));   // PL-016 S2: town siege sectors
        e.registerAboveAll("campaign_nuke", (gui, g, partial, w, h) -> NukeInterceptHud.render(g, w, h));   // CZ-1 nuke intercept, under the kill notice
        e.registerAboveAll("campaign_kill", (gui, g, partial, w, h) -> CampaignKillHud.render(g, w, h));
    }
}
