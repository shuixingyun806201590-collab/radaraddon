package com.yourname.radaraddon.campaign.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Forge-bus listener: drop HUD warnings, kill notices, the contest HUD and the nuke-intercept HUD / siren when leaving a world. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CampaignThreatHudLogout {
    private CampaignThreatHudLogout() {}

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ClientLevel) SiegeHud.clearRings();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { CampaignThreatHud.clear(); CampaignKillHud.clear(); ContestHud.clear(); NukeIntercept.clear(); }
}
