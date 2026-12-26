package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Spruce and birch are fixed-colour even in biome-blended vanilla worlds. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID, value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class FalloutLeaves {
    private FalloutLeaves() {}

    @SubscribeEvent
    public static void register(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, index) -> {
            int rgb = state.is(Blocks.SPRUCE_LEAVES) ? FoliageColor.getEvergreenColor() : FoliageColor.getBirchColor();
            return level==null || pos==null ? rgb : FalloutTint.tint(rgb,1,pos.getX(),pos.getZ());
        }, Blocks.SPRUCE_LEAVES, Blocks.BIRCH_LEAVES);
    }
}
