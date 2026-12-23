package com.yourname.radaraddon.mixin.dh;

import com.yourname.radaraddon.dhground.DhLightScan;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "loaderCommon.forge.com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper", remap = false)
abstract class MixinDhLightScan {
    @Redirect(method = "getWorldBlockLightPosList", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkAccess;m_284254_(Ljava/util/function/BiConsumer;)V"))
    private void radaraddon$scanLights(ChunkAccess chunk, BiConsumer<BlockPos, BlockState> out) {
        DhLightScan.collect(chunk, out);
    }
}
