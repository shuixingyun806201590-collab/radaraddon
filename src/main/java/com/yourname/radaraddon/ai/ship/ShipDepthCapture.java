package com.yourname.radaraddon.ai.ship;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/**
 * What a ShipDepthWorker needs to rebuild one world's vanilla noise generator on its own thread (the RD-1 / AmmoVanillaHeightColumn
 * pattern): immutable settings, the noise registry, the seed and the build height. Holds no Level and no live generator. Top-level class.
 */
final class ShipDepthCapture {
	final int id;
	final BiomeSource biomes;
	final Holder<NoiseGeneratorSettings> settings;
	final HolderGetter<NormalNoise.NoiseParameters> noises;
	final long seed;
	final LevelHeightAccessor height;

	ShipDepthCapture(int id, BiomeSource biomes, Holder<NoiseGeneratorSettings> settings, HolderGetter<NormalNoise.NoiseParameters> noises,
			long seed, LevelHeightAccessor height) {
		this.id = id;
		this.biomes = biomes;
		this.settings = settings;
		this.noises = noises;
		this.seed = seed;
		this.height = height;
	}
}
