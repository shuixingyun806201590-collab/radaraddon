package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.world.ChunkHolderIndex;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.Executor;

/**
 * PERF-1: keeps the ChunkMap's {@link ChunkHolderIndex} in step at the end of updateFutures, the only place a holder's
 * full / ticking futures change. Woven into vanilla: may hard-reference radaraddon. No inner classes.
 */
@Mixin(ChunkHolder.class)
public abstract class MixinChunkHolderIndex {

    @Inject(
            method = {
                    "updateFutures(Lnet/minecraft/server/level/ChunkMap;Ljava/util/concurrent/Executor;)V",
                    "m_143003_(Lnet/minecraft/server/level/ChunkMap;Ljava/util/concurrent/Executor;)V"
            },
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void radaraddon$noteFutures(ChunkMap map, Executor executor, CallbackInfo ci) {
        ChunkHolderIndex.noteFutures((ChunkHolder) (Object) this, map);
    }
}
