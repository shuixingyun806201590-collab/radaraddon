package com.yourname.radaraddon.munitions.kg;

import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** KG bombs and racks go into the existing heavy-bomb creative tab (radaraddon:heavy_bombs). */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class KgBombCreative {
    private KgBombCreative() {}

    @SubscribeEvent
    public static void tab(BuildCreativeModeTabContentsEvent e) {
        if (!e.getTabKey().equals(com.yourname.radaraddon.munitions.heavy.HeavyBombRegistry.TAB.getKey())) return;
        e.accept(KgBombRegistry.RACK_ITEM.get());
        KgBombRegistry.BOMBS.values().forEach(i -> e.accept(i.get()));
        KgBombRegistry.BAY_ITEMS.values().forEach(i -> e.accept(i.get()));
    }
}
