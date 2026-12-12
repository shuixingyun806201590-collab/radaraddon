package com.yourname.radaraddon.mixin;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.function.Predicate;

/** Reject an incompatible complete village plan before structure references/beardification/block placement. */
@Mixin(Structure.class)
public abstract class MixinContinentStructurePlacement {
    @Unique private static volatile Method radaraddon$continentStructurePolicy;

    @Inject(method = {
            "generate(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/world/level/biome/BiomeSource;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;JLnet/minecraft/world/level/ChunkPos;ILnet/minecraft/world/level/LevelHeightAccessor;Ljava/util/function/Predicate;)Lnet/minecraft/world/level/levelgen/structure/StructureStart;",
            "m_226596_(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/world/level/biome/BiomeSource;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;JLnet/minecraft/world/level/ChunkPos;ILnet/minecraft/world/level/LevelHeightAccessor;Ljava/util/function/Predicate;)Lnet/minecraft/world/level/levelgen/structure/StructureStart;"},
            at = @At("RETURN"), cancellable = true, remap = false, require = 1)
    private void radaraddon$checkContinentStructure(RegistryAccess registries, ChunkGenerator generator, BiomeSource biomes,
            RandomState randomState, StructureTemplateManager templates, long seed, ChunkPos chunk, int references,
            LevelHeightAccessor height, Predicate<Holder<Biome>> validBiome, CallbackInfoReturnable<StructureStart> result) {
        try {
            Method hook = radaraddon$continentStructurePolicy;
            if (hook == null) radaraddon$continentStructurePolicy = hook = Class.forName(
                    "com.yourname.radaraddon.worldgen.continent.ContinentPlacementGuards")
                    .getMethod("validateStructure", Structure.class, RegistryAccess.class, ChunkGenerator.class, long.class, StructureStart.class);
            StructureStart checked = (StructureStart) hook.invoke(null, this, registries, generator, seed, result.getReturnValue());
            if (checked != result.getReturnValue()) result.setReturnValue(checked);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException("Continent structure policy failed", cause);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Continent structure policy bridge is missing", failure);
        }
    }
}
