package com.yourname.radaraddon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yourname.radaraddon.world.ReadyGrassArea;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.SpreadingSnowyDirtBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Forge already defers grass changes without neighbours. A ticket alone does not make those neighbours ready. */
@Mixin(SpreadingSnowyDirtBlock.class)
public abstract class MixinGrassReadyArea {
    @WrapOperation(method = {
            "randomTick(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V",
            "m_213898_(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isAreaLoaded(Lnet/minecraft/core/BlockPos;I)Z"),
            remap = false, require = 2, allow = 2)
    private boolean radaraddon$readyArea(ServerLevel level, BlockPos pos, int radius, Operation<Boolean> original) {
        return original.call(level, pos, radius) && ReadyGrassArea.ready(level, pos, radius);
    }
}
