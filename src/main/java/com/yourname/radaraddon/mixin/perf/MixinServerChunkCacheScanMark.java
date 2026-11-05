package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.world.ChunkHolderIndex;
import net.minecraft.server.level.ServerChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * PERF-2b (spark 11-03): marks tickChunks' own ChunkMap.getChunks() call, set just before the invoke and cleared just after, so
 * ChunkHolderIndex knows its caller without walking the stack (ChunkScanCaller was 1.03 % of the busy server thread). Optional:
 * not woven, that call is walked as before. Woven into vanilla: may hard-reference radaraddon. No inner classes.
 */
@Mixin(ServerChunkCache.class)
public abstract class MixinServerChunkCacheScanMark {

    @Inject(
            method = {"tickChunks()V", "m_8490_()V"},
            at = {
                    @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;getChunks()Ljava/lang/Iterable;"),
                    @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;m_140416_()Ljava/lang/Iterable;")
            },
            remap = false,
            require = 0
    )
    private void radaraddon$markChunkScan(CallbackInfo ci) {
        ChunkHolderIndex.markTickChunks(((ServerChunkCache) (Object) this).chunkMap);
    }

    @Inject(
            method = {"tickChunks()V", "m_8490_()V"},
            at = {
                    @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;getChunks()Ljava/lang/Iterable;", shift = At.Shift.AFTER),
                    @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;m_140416_()Ljava/lang/Iterable;", shift = At.Shift.AFTER)
            },
            remap = false,
            require = 0
    )
    private void radaraddon$unmarkChunkScan(CallbackInfo ci) {
        ChunkHolderIndex.unmarkTickChunks();
    }
}
