package com.yourname.radaraddon.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;

/** Reject a pending spawn square for this attempt only. Vanilla reads BOTH states
 * before calling isValidEmptySpawnBlock. Other players and mob timers stay vanilla. */
@Mixin(value = PhantomSpawner.class, remap = false)
public abstract class MixinPhantomReadySpawn {
    @Unique
    private static boolean radaraddon$pending(ServerLevel level, BlockPos pos) {
        return level.getClass() == ServerLevel.class && !level.isDebug() && level.getServer().isSameThread()
                && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null;
    }

    @Group(name = "radaraddonPhantomBlock", min = 1, max = 1)
    @Redirect(method = "tick(Lnet/minecraft/server/level/ServerLevel;ZZ)I",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$spawnBlockDev(ServerLevel level, BlockPos pos) {
        return radaraddon$pending(level, pos) ? Blocks.BEDROCK.defaultBlockState() : level.getBlockState(pos);
    }

    @Group(name = "radaraddonPhantomBlock", min = 1, max = 1)
    @Redirect(method = "m_7995_(Lnet/minecraft/server/level/ServerLevel;ZZ)I",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$spawnBlockSrg(ServerLevel level, BlockPos pos) {
        return radaraddon$pending(level, pos) ? Blocks.BEDROCK.defaultBlockState() : level.getBlockState(pos);
    }

    @Group(name = "radaraddonPhantomFluid", min = 1, max = 1)
    @Redirect(method = "tick(Lnet/minecraft/server/level/ServerLevel;ZZ)I",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"),
            remap = false, require = 0)
    private FluidState radaraddon$spawnFluidDev(ServerLevel level, BlockPos pos) {
        return radaraddon$pending(level, pos) ? Fluids.EMPTY.defaultFluidState() : level.getFluidState(pos);
    }

    @Group(name = "radaraddonPhantomFluid", min = 1, max = 1)
    @Redirect(method = "m_7995_(Lnet/minecraft/server/level/ServerLevel;ZZ)I",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;m_6425_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"),
            remap = false, require = 0)
    private FluidState radaraddon$spawnFluidSrg(ServerLevel level, BlockPos pos) {
        return radaraddon$pending(level, pos) ? Fluids.EMPTY.defaultFluidState() : level.getFluidState(pos);
    }
}
