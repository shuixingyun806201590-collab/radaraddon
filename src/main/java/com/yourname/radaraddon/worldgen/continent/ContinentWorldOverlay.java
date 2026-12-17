package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;

import java.lang.reflect.InvocationTargetException;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Installs a regional router on the overworld generator instance, after registries resolve the modpack's original
 * settings. No registry entry or original generator field is replaced. Minecraft's generator codec still writes the
 * original holder; other dimensions using that same holder never see this runtime overlay.
 */
public final class ContinentWorldOverlay {
	public static final ResourceKey<NoiseGeneratorSettings> RECIPE = ResourceKey.create(Registries.NOISE_SETTINGS,
			new ResourceLocation("radaraddon", "continent_v2/overworld"));
	public static final ResourceKey<NoiseGeneratorSettings> RECIPE_V3 = ResourceKey.create(Registries.NOISE_SETTINGS,
			new ResourceLocation("radaraddon", "continent_v3/overworld"));
	private static final String SETTER = "radaraddon$setRegionalTerrainSettings";
	private static final Map<NoiseBasedChunkGenerator, Holder<NoiseGeneratorSettings>> ORIGINALS =
			Collections.synchronizedMap(new WeakHashMap<>());

	private ContinentWorldOverlay() {}

	public static Holder<NoiseGeneratorSettings> recipe(RegistryAccess registries) {
		return registries.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(RECIPE);
	}

	/** Saved guides select their own terrain recipe; loading v2 must never opt into v3's closed surface. */
	public static Holder<NoiseGeneratorSettings> recipe(RegistryAccess registries, int version) {
		if (!ContinentGuide.readable(version)) throw new IllegalArgumentException("Unsupported continent recipe " + version);
		return registries.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(version == 2 ? RECIPE : RECIPE_V3);
	}

	/** Identity used by caches and safety gates; querying it never serializes the runtime-only graph. */
	public static Holder<NoiseGeneratorSettings> originalSettings(NoiseBasedChunkGenerator generator) {
		Holder<NoiseGeneratorSettings> original = ORIGINALS.get(generator);
		return original == null ? generator.generatorSettings() : original;
	}

	/**
	 * The v2 guide's beds/water and native cell interpolation assume these values. Preserve unusual presets unchanged
	 * rather than silently replacing their global sea, fluid, vertical bounds or random algorithm with vanilla values.
	 * Surface rules, biome source, aquifer/ore switches and all densities may differ and remain the original world's.
	 */
	public static boolean compatibleBase(NoiseGeneratorSettings original, NoiseGeneratorSettings continent) {
		return original.noiseSettings().equals(continent.noiseSettings())
				&& original.defaultBlock().equals(continent.defaultBlock())
				&& original.defaultFluid().equals(continent.defaultFluid())
				&& original.seaLevel() == continent.seaLevel()
				&& original.useLegacyRandomSource() == continent.useLegacyRandomSource();
	}

	/** Only the fifteen router entries change; every original non-router setting is preserved verbatim. */
	public static NoiseGeneratorSettings combine(NoiseGeneratorSettings original, NoiseGeneratorSettings continent,
			ContinentTransitionSampler sampler) {
		if (!compatibleBase(original, continent))
			throw new IllegalArgumentException("This overworld's height/cell, block/fluid, sea or random settings do not support TERR-2 v2");
		NoiseRouter a = original.noiseRouter(), b = continent.noiseRouter();
		NoiseRouter router = new NoiseRouter(
				blend(a.barrierNoise(), b.barrierNoise(), sampler),
				blend(a.fluidLevelFloodednessNoise(), b.fluidLevelFloodednessNoise(), sampler),
				blend(a.fluidLevelSpreadNoise(), b.fluidLevelSpreadNoise(), sampler),
				blend(a.lavaNoise(), b.lavaNoise(), sampler),
				blend(a.temperature(), b.temperature(), sampler),
				blend(a.vegetation(), b.vegetation(), sampler),
				blend(a.continents(), b.continents(), sampler),
				blend(a.erosion(), b.erosion(), sampler),
				blend(a.depth(), b.depth(), sampler),
				blend(a.ridges(), b.ridges(), sampler),
				new ContinentRegionDensity(a.initialDensityWithoutJaggedness(), b.initialDensityWithoutJaggedness(), sampler,
						ContinentRegionDensity.Mode.INITIAL),
				new ContinentRegionDensity(a.finalDensity(), b.finalDensity(), sampler, ContinentRegionDensity.Mode.FINAL),
				blend(a.veinToggle(), b.veinToggle(), sampler),
				blend(a.veinRidged(), b.veinRidged(), sampler),
				blend(a.veinGap(), b.veinGap(), sampler));
		return new NoiseGeneratorSettings(original.noiseSettings(), original.defaultBlock(), original.defaultFluid(), router,
				original.surfaceRule(), original.spawnTarget(), original.seaLevel(), original.disableMobGeneration(),
				original.isAquifersEnabled(), original.oreVeinsEnabled(), original.useLegacyRandomSource());
	}

	private static DensityFunction blend(DensityFunction a, DensityFunction b, ContinentTransitionSampler sampler) {
		return new ContinentRegionDensity(a, b, sampler, ContinentRegionDensity.Mode.SCALAR);
	}

	/** Must run before ServerLevel/ChunkMap creates the live RandomState. Failure stops startup before generation. */
	public static void install(NoiseBasedChunkGenerator generator, NoiseGeneratorSettings continent,
			ContinentTransitionSampler sampler) {
		if (ORIGINALS.containsKey(generator)) throw new IllegalStateException("Regional continent overlay already installed");
		Holder<NoiseGeneratorSettings> original = generator.generatorSettings();
		Holder<NoiseGeneratorSettings> runtime = Holder.direct(combine(original.value(), continent, sampler));
		setRuntime(generator, runtime);
		if (generator.generatorSettings() != runtime)
			throw new IllegalStateException("Regional continent getter hook did not supply its runtime settings");
		ORIGINALS.put(generator, original);
	}

	/** A reused generator must not retain a previous server's sampler. Normally each server owns a fresh generator. */
	public static void clear(NoiseBasedChunkGenerator generator) {
		if (ORIGINALS.containsKey(generator)) {
			setRuntime(generator, null);
			ORIGINALS.remove(generator);
		}
	}

	private static void setRuntime(NoiseBasedChunkGenerator generator, Holder<NoiseGeneratorSettings> value) {
		try {
			generator.getClass().getMethod(SETTER, Holder.class).invoke(generator, value);
		} catch (InvocationTargetException failure) {
			Throwable cause = failure.getCause();
			if (cause instanceof RuntimeException exception) throw exception;
			if (cause instanceof Error error) throw error;
			throw new IllegalStateException("Regional terrain settings hook failed", cause);
		} catch (ReflectiveOperationException failure) {
			throw new IllegalStateException("Regional terrain settings hook is missing; refusing to generate a different world", failure);
		}
	}
}
