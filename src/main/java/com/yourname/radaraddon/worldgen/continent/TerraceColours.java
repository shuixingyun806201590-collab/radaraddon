package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TerraceColours {
    private TerraceColours() {}

    @SubscribeEvent
    public static void register(RegisterColorHandlersEvent.Block event) {
        event.register((s, level, pos, tint) -> level == null || pos == null ? GrassColor.getDefaultColor()
                : BiomeColors.getAverageGrassColor(level, pos), TerracePalette.forMaterial(Blocks.GRASS_BLOCK));
    }
}
