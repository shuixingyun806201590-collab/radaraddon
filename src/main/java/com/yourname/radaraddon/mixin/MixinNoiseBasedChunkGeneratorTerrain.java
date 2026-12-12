package com.yourname.radaraddon.mixin;

import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Runtime-only getter override: the original settings field and its serialization remain untouched. */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class MixinNoiseBasedChunkGeneratorTerrain {
	@Unique private volatile Holder<NoiseGeneratorSettings> radaraddon$regionalTerrainSettings;
	@Unique private static volatile Method radaraddon$beforeContinentCarvers;
	@Unique private static volatile Method radaraddon$afterContinentCarvers;

	/** Called reflectively so the woven vanilla class has no hard dependency on a mod implementation or interface. */
	@Unique
	public void radaraddon$setRegionalTerrainSettings(Holder<NoiseGeneratorSettings> settings) {
		radaraddon$regionalTerrainSettings = settings;
	}

	// AP remapping is disabled by the project. 1.20.1 official and MCPConfig SRG names are both explicit.
	@Inject(method = {"generatorSettings()Lnet/minecraft/core/Holder;", "m_224341_()Lnet/minecraft/core/Holder;"},
			at = @At("RETURN"), cancellable = true, remap = false, require = 1)
	private void radaraddon$regionalTerrainSettings(CallbackInfoReturnable<Holder<NoiseGeneratorSettings>> result) {
		Holder<NoiseGeneratorSettings> runtime = radaraddon$regionalTerrainSettings;
		if (runtime != null) result.setReturnValue(runtime);
	}

	@Inject(method = {
			"applyCarvers(Lnet/minecraft/server/level/WorldGenRegion;JLnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/biome/BiomeManager;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/GenerationStep$Carving;)V",
			"m_213679_(Lnet/minecraft/server/level/WorldGenRegion;JLnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/biome/BiomeManager;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/GenerationStep$Carving;)V"},
			at = @At("HEAD"), remap = false, require = 1)
	private void radaraddon$protectContinentCarvers(WorldGenRegion region, long seed, RandomState randomState,
			BiomeManager biomes, StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step, CallbackInfo callback) {
		try {
			Method hook = radaraddon$beforeContinentCarvers;
			if (hook == null) radaraddon$beforeContinentCarvers = hook = Class.forName(
					"com.yourname.radaraddon.worldgen.continent.ContinentGenerationSurface")
					.getMethod("beforeCarvers", WorldGenRegion.class, ChunkAccess.class, GenerationStep.Carving.class);
			hook.invoke(null, region, chunk, step);
		} catch (ReflectiveOperationException failure) {
			throw radaraddon$continentHookFailure(failure);
		}
	}

	@Inject(method = {
			"applyCarvers(Lnet/minecraft/server/level/WorldGenRegion;JLnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/biome/BiomeManager;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/GenerationStep$Carving;)V",
			"m_213679_(Lnet/minecraft/server/level/WorldGenRegion;JLnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/biome/BiomeManager;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/GenerationStep$Carving;)V"},
			at = @At("RETURN"), remap = false, require = 1)
	private void radaraddon$fillContinentWater(WorldGenRegion region, long seed, RandomState randomState,
			BiomeManager biomes, StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step, CallbackInfo callback) {
		try {
			Method hook = radaraddon$afterContinentCarvers;
			if (hook == null) radaraddon$afterContinentCarvers = hook = Class.forName(
					"com.yourname.radaraddon.worldgen.continent.ContinentGenerationSurface")
					.getMethod("afterCarvers", WorldGenRegion.class, ChunkAccess.class);
			hook.invoke(null, region, chunk);
		} catch (ReflectiveOperationException failure) {
			throw radaraddon$continentHookFailure(failure);
		}
	}

	@Unique
	private static RuntimeException radaraddon$continentHookFailure(ReflectiveOperationException failure) {
		Throwable cause = failure instanceof InvocationTargetException invocation ? invocation.getCause() : failure;
		if (cause instanceof RuntimeException runtime) return runtime;
		if (cause instanceof Error error) throw error;
		return new IllegalStateException("Continent pre-decoration terrain hook failed", cause);
	}
}
