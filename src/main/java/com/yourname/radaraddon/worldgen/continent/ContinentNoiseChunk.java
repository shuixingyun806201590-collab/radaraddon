package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

/** Only exposes vanilla's protected block query; all interpolation and aquifer work stays in NoiseChunk. */
public final class ContinentNoiseChunk extends NoiseChunk {
	ContinentNoiseChunk(int cells, RandomState state, int x, int z, NoiseSettings range,
			NoiseGeneratorSettings settings, Aquifer.FluidPicker fluids) {
		// Vanilla's zero-contribution BeardifierMarker is protected. Its public empty-structure equivalent is exact.
		super(cells, state, x, z, range, new Beardifier(
				it.unimi.dsi.fastutil.objects.ObjectLists.<Beardifier.Rigid>emptyList().iterator(),
				it.unimi.dsi.fastutil.objects.ObjectLists.<net.minecraft.world.level.levelgen.structure.pools.JigsawJunction>emptyList().iterator()),
				settings, fluids, Blender.empty());
	}

	BlockState state() { return getInterpolatedState(); }
}
