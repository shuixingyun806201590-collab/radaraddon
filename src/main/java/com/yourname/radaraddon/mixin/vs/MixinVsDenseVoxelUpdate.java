package com.yourname.radaraddon.mixin.vs;

import net.minecraft.world.level.chunk.LevelChunkSection;
import org.joml.Vector3ic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.core.apigame.world.chunks.TerrainUpdate;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

/**
 * VS chunk-to-physics voxel conversion with one BlockStateInfo lookup per distinct state ({@code VsDenseTerrainFast}).
 * Returns VS's own result path when the helper declines. Top-level class.
 */
@Mixin(value = VSGameUtilsKt.class, remap = false)
public abstract class MixinVsDenseVoxelUpdate {

    @Inject(method = "toDenseVoxelUpdate", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void radaraddon$denseFast(LevelChunkSection section, Vector3ic chunkPos,
                                             CallbackInfoReturnable<TerrainUpdate> cir) {
        TerrainUpdate fast = com.yourname.radaraddon.vs2.VsDenseTerrainFast.build(section, chunkPos);
        if (fast != null) cir.setReturnValue(fast);
    }
}
