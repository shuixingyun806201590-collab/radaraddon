package com.yourname.radaraddon.gps;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/** Detached immutable inputs captured on the server thread. Never includes a live Level. */
record GpsSeedBlueprint(BiomeSource biomes,Holder<NoiseGeneratorSettings> settings,HolderGetter<NormalNoise.NoiseParameters> noises,
                        long seed,LevelHeightAccessor height,int sea) {}
