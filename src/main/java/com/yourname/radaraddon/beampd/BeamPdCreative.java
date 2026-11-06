package com.yourname.radaraddon.beampd;

import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** LZ-1: next to SeaRAM in the fleet-missile creative tab (the anti-missile page). */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BeamPdCreative {
    private BeamPdCreative() {}

    @SubscribeEvent
    public static void tab(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey().equals(com.yourname.radaraddon.fleet.FleetRegistry.TAB.getKey())) e.accept(BeamPdRegistry.ITEM.get());
    }
}
