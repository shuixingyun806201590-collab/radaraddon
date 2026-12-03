package com.yourname.radaraddon.mixin.perf;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yourname.radaraddon.world.AiShipBiomeReads;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Wrap the existing call rather than replace VS Addition's world-space biome conversion. */
@Mixin(value = ServerChunkCache.class, remap = false)
public abstract class MixinAiShipBiomeScope {
    @WrapOperation(method = "m_8490_()V", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/ServerLevel;m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V", remap = false), require = 1, remap = false)
    private void radaraddon$aiBiomeScope(ServerLevel level, LevelChunk chunk, int randomTicks, Operation<Void> original) {
        ServerLevel previous = AiShipBiomeReads.enter(level, chunk);
        try { original.call(level, chunk, randomTicks); }
        finally { AiShipBiomeReads.exit(previous); }
    }
}
