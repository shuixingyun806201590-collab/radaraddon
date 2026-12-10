package com.yourname.radaraddon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/** Lava already defers fire checks at unloaded cells; pending FULL futures are not readable cells either. */
@Mixin(LavaFluid.class)
public abstract class MixinLavaReadyCells {
    @Group(name = "radaraddonLavaLoaded", min = 2, max = 2)
    @WrapOperation(method = "m_213812_(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/material/FluidState;Lnet/minecraft/util/RandomSource;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;m_46749_(Lnet/minecraft/core/BlockPos;)Z"),
            remap = false, require = 0)
    private boolean radaraddon$loadedSrg(Level level, BlockPos pos, Operation<Boolean> original) {
        return original.call(level, pos) && radaraddon$ready(level, pos);
    }

    @Group(name = "radaraddonLavaLoaded", min = 2, max = 2)
    @WrapOperation(method = "randomTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/material/FluidState;Lnet/minecraft/util/RandomSource;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isLoaded(Lnet/minecraft/core/BlockPos;)Z"),
            remap = false, require = 0)
    private boolean radaraddon$loadedNamed(Level level, BlockPos pos, Operation<Boolean> original) {
        return original.call(level, pos) && radaraddon$ready(level, pos);
    }

    @Group(name = "radaraddonLavaNeighbours", min = 2, max = 2)
    @WrapOperation(method = {
            "m_76245_(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z",
            "isFlammable(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelReader;m_46805_(Lnet/minecraft/core/BlockPos;)Z"),
            remap = false, require = 0)
    private boolean radaraddon$neighbourSrg(LevelReader level, BlockPos pos, Operation<Boolean> original) {
        return original.call(level, pos) && radaraddon$ready(level, pos);
    }

    @Group(name = "radaraddonLavaNeighbours", min = 2, max = 2)
    @WrapOperation(method = {
            "isFlammable(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z",
            "isFlammable(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelReader;hasChunkAt(Lnet/minecraft/core/BlockPos;)Z"),
            remap = false, require = 0)
    private boolean radaraddon$neighbourNamed(LevelReader level, BlockPos pos, Operation<Boolean> original) {
        return original.call(level, pos) && radaraddon$ready(level, pos);
    }

    @Unique
    private static boolean radaraddon$ready(LevelReader level, BlockPos pos) {
        if (!(level instanceof ServerLevel server) || server.getClass() != ServerLevel.class
                || !server.getServer().isSameThread()) return true;
        return server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }
}
