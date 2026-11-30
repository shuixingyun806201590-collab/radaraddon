package com.yourname.radaraddon.mixin.dh;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = WorldGenRegion.class, remap = false)
abstract class MixinWorldGenRegionHeightRead {
    @WrapOperation(method = "m_6924_(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/WorldGenRegion;m_6325_(II)Lnet/minecraft/world/level/chunk/ChunkAccess;", remap = false), require = 0, remap = false)
    private ChunkAccess radaraddon$heightChunkLookup(WorldGenRegion receiver, int x, int z, Operation<ChunkAccess> original) {
        if (receiver != (Object) this) return original.call(receiver, x, z);
        return radaraddon$chunkForHeightRead(receiver, x, z, original);
    }

    // DH is the sole overriding subclass. Ordinary worldgen and other region subclasses
    // keep the actual invocation, including other wrappers installed on that call.
    protected ChunkAccess radaraddon$chunkForHeightRead(WorldGenRegion receiver, int x, int z, Operation<ChunkAccess> original) {
        return original.call(receiver, x, z);
    }
}
