package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.world.AiShipBiomeReads;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ServerChunkCache.class, priority = 2100, remap = false)
public abstract class MixinAiShipBiomeNoWait {
    @Inject(method = "m_7587_(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void radaraddon$nullableBiomeOnly(int x, int z, ChunkStatus status, boolean create,
                                            CallbackInfoReturnable<ChunkAccess> cir) {
        ServerChunkCache source = (ServerChunkCache) (Object) this;
        if (source.getLevel() instanceof ServerLevel level && AiShipBiomeReads.skip(level, x, z, status, create))
            cir.setReturnValue(null);
    }
}
