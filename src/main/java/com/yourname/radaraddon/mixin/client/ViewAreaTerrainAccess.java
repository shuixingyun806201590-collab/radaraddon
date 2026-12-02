package com.yourname.radaraddon.mixin.client;

import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The caller must compare the returned slot's origin with the requested section. */
@Mixin(ViewArea.class)
public interface ViewAreaTerrainAccess {
    // Keep the invoker on the same production namespace as the terrain accessor.
    @Invoker(value = "m_110866_", remap = false)
    ChunkRenderDispatcher.RenderChunk radaraddon$getTerrainRenderChunk(BlockPos origin);
}
