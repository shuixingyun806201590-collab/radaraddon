package com.yourname.radaraddon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yourname.radaraddon.world.FlightReadScope;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import com.yourname.radaraddon.world.RiderChunkGate;
import com.yourname.radaraddon.world.FlightStructureRead;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/** Keep the original biome operation (including VS world-space conversion), only avoid waiting for BIOMES. */
@Mixin(net.minecraft.advancements.critereon.LocationPredicate.class)
public abstract class MixinFlightLocationBiome {
    @Group(name = "radaraddonFlightLocation", min = 1, max = 1)
    @WrapOperation(method = {"matches(Lnet/minecraft/server/level/ServerLevel;DDD)Z", "m_52617_(Lnet/minecraft/server/level/ServerLevel;DDD)Z"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;m_204166_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"), remap = false, require = 0)
    private Holder<Biome> radaraddon$biomeSrg(ServerLevel level, BlockPos pos, Operation<Holder<Biome>> original) {
        return radaraddon$biome(level, pos, original);
    }

    @Group(name = "radaraddonFlightLocation", min = 1, max = 1)
    @WrapOperation(method = {"matches(Lnet/minecraft/server/level/ServerLevel;DDD)Z", "m_52617_(Lnet/minecraft/server/level/ServerLevel;DDD)Z"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getBiome(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"), remap = false, require = 0)
    private Holder<Biome> radaraddon$biomeNamed(ServerLevel level, BlockPos pos, Operation<Holder<Biome>> original) {
        return radaraddon$biome(level, pos, original);
    }

    @Group(name = "radaraddonFlightStructure", min = 1, max = 1)
    @WrapOperation(method = {"matches(Lnet/minecraft/server/level/ServerLevel;DDD)Z", "m_52617_(Lnet/minecraft/server/level/ServerLevel;DDD)Z"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/StructureManager;getStructureWithPieceAt(Lnet/minecraft/core/BlockPos;Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/world/level/levelgen/structure/StructureStart;"), remap = false, require = 0)
    private StructureStart radaraddon$getStructureWithPieceAt(StructureManager manager, BlockPos pos, ResourceKey<Structure> key,
            Operation<StructureStart> original, ServerLevel level, double x, double y, double z) {
        if (!RiderChunkGate.flightLocation(level, pos)) return original.call(manager, pos, key);
        return FlightStructureRead.find(level, manager, pos, key);
    }

    @Group(name = "radaraddonFlightStructure", min = 1, max = 1)
    @WrapOperation(method = {"matches(Lnet/minecraft/server/level/ServerLevel;DDD)Z", "m_52617_(Lnet/minecraft/server/level/ServerLevel;DDD)Z"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/StructureManager;m_220488_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/world/level/levelgen/structure/StructureStart;"), remap = false, require = 0)
    private StructureStart radaraddon$m_220488_(StructureManager manager, BlockPos pos, ResourceKey<Structure> key,
            Operation<StructureStart> original, ServerLevel level, double x, double y, double z) {
        if (!RiderChunkGate.flightLocation(level, pos)) return original.call(manager, pos, key);
        return FlightStructureRead.find(level, manager, pos, key);
    }

    @Unique
    private Holder<Biome> radaraddon$biome(ServerLevel level, BlockPos pos, Operation<Holder<Biome>> original) {
        if (!com.yourname.radaraddon.world.RiderChunkGate.flightLocation(level, pos)) return original.call(level, pos);
        Object previous = FlightReadScope.enterLocation(level);
        try { return original.call(level, pos); }
        finally { FlightReadScope.leaveLocation(previous); }
    }
}
