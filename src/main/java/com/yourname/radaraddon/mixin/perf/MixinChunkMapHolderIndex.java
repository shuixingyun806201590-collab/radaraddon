package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.world.ChunkHolderIndex;
import com.yourname.radaraddon.world.ChunkIndexHost;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * PERF-1: each ChunkMap carries a {@link ChunkHolderIndex}; getChunks gives vanilla tickChunks and VS's postTick only the
 * indexed (loaded / block-ticking) holders instead of every holder. Everyone else, and anything the index cannot vouch for,
 * gets vanilla's answer. Woven into vanilla: may hard-reference radaraddon. No inner classes.
 */
@Mixin(ChunkMap.class)
public abstract class MixinChunkMapHolderIndex implements ChunkIndexHost {

    @Unique
    private final ChunkHolderIndex radaraddon$index = new ChunkHolderIndex();

    @Override
    public ChunkHolderIndex radaraddon$holderIndex() {
        return radaraddon$index;
    }

    @Inject(
            method = {"getChunks()Ljava/lang/Iterable;", "m_140416_()Ljava/lang/Iterable;"},
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void radaraddon$loadedOnly(CallbackInfoReturnable<Iterable<ChunkHolder>> cir) {
        Iterable<ChunkHolder> loaded = ChunkHolderIndex.chunksFor((ChunkMap) (Object) this);
        if (loaded != null) cir.setReturnValue(loaded);
    }
}
