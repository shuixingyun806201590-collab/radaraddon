package com.yourname.radaraddon.munition.terrain;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/** Constructed on and confined to one of the two height workers. */
final class AmmoVanillaHeightSampler {
    final NoiseBasedChunkGenerator generator;
    final RandomState random;
    AmmoVanillaHeightSampler(BiomeSource biomes, Holder<NoiseGeneratorSettings> settings,
                             HolderGetter<NormalNoise.NoiseParameters> noises, long seed) {
        generator = new NoiseBasedChunkGenerator(biomes, settings);
        random = RandomState.create(settings.value(), noises, seed);
    }
}
