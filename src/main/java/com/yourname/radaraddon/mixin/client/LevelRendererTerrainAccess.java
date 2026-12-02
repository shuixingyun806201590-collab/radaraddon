package com.yourname.radaraddon.mixin.client;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read the renderer's own terrain slots without guessing from a load radius. */
@Mixin(LevelRenderer.class)
public interface LevelRendererTerrainAccess {
    @Accessor("viewArea")
    ViewArea radaraddon$getTerrainViewArea();
}
