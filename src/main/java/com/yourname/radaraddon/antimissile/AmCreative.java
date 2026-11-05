package com.yourname.radaraddon.antimissile;

import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** SeaRAM goes into the existing fleet-missile creative tab (the Sea Sparrow box and its round are listed there already). */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AmCreative {
    private AmCreative() {}

    @SubscribeEvent
    public static void tab(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey().equals(com.yourname.radaraddon.fleet.FleetRegistry.TAB.getKey())) e.accept(AmRegistry.SEARAM_ITEM.get());
    }
}
