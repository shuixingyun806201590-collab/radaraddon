package com.yourname.radaraddon.munition.terrain;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.LevelHeightAccessor;
import com.yourname.radaraddon.worldgen.continent.ContinentNativeColumns;

/** Constructed on and confined to one of the two height workers. */
final class AmmoVanillaHeightSampler {
    final ContinentNativeColumns columns;
    AmmoVanillaHeightSampler(Holder<NoiseGeneratorSettings> settings,
                             HolderGetter<NormalNoise.NoiseParameters> noises, long seed, LevelHeightAccessor height) {
        RandomState random = RandomState.create(settings.value(), noises, seed);
        columns = ContinentNativeColumns.evenAndEdgeGrid(settings.value(), random, height);
    }
}
