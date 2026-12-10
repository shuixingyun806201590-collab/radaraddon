package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

/** Only exposes vanilla's protected block query; all interpolation and aquifer work stays in NoiseChunk. */
public final class ContinentNoiseChunk extends NoiseChunk {
	ContinentNoiseChunk(int cells, RandomState state, int x, int z, NoiseSettings range,
			NoiseGeneratorSettings settings, Aquifer.FluidPicker fluids) {
		// Detached native columns have no structures. Do not construct a real Beardifier: structure mods
		// initialize its extra state through forStructuresInChunk, which this detached sampler never calls.
		super(cells, state, x, z, range, ContinentNoStructures.INSTANCE,
				settings, fluids, Blender.empty());
	}

	BlockState state() { return getInterpolatedState(); }
}
