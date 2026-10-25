package com.yourname.radaraddon.campaign.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client tick for {@link ContestHud} (transport chime, klaxon, voice); was in the removed /contesthud demo. Top-level class. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class ContestHudTick {
    private ContestHudTick() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase == TickEvent.Phase.END) ContestHud.tick();
    }
}
