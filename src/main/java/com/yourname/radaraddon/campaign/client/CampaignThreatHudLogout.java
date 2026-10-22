package com.yourname.radaraddon.campaign.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Forge-bus listener: drop HUD warnings and kill notices when leaving a world. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CampaignThreatHudLogout {
    private CampaignThreatHudLogout() {}

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { CampaignThreatHud.clear(); CampaignKillHud.clear(); }
}
