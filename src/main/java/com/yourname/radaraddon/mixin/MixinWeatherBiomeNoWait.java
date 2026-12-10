package com.yourname.radaraddon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yourname.radaraddon.world.FlightReadScope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/** Keep the original biome operation (including VS world-space conversion), only avoid waiting for BIOMES. */
@Mixin(ServerLevel.class)
public abstract class MixinWeatherBiomeNoWait {
    @Group(name = "radaraddonWeatherBiome", min = 1, max = 1)
    @WrapOperation(method = {"tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V", "m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;m_204166_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"), remap = false, require = 0)
    private Holder<Biome> radaraddon$biomeSrg(ServerLevel level, BlockPos pos, Operation<Holder<Biome>> original) {
        return radaraddon$biome(level, pos, original);
    }

    @Group(name = "radaraddonWeatherBiome", min = 1, max = 1)
    @WrapOperation(method = {"tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V", "m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getBiome(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"), remap = false, require = 0)
    private Holder<Biome> radaraddon$biomeNamed(ServerLevel level, BlockPos pos, Operation<Holder<Biome>> original) {
        return radaraddon$biome(level, pos, original);
    }

    @Unique
    private Holder<Biome> radaraddon$biome(ServerLevel level, BlockPos pos, Operation<Holder<Biome>> original) {
        if (!level.getServer().isSameThread()) return original.call(level, pos);
        Object previous = FlightReadScope.enterWeather(level);
        try { return original.call(level, pos); }
        finally { FlightReadScope.leaveWeather(previous); }
    }
}
