package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import java.util.Arrays;

/** Stateless equivalent of vanilla's protected BeardifierMarker, only for detached native columns. */
enum ContinentNoStructures implements DensityFunctions.BeardifierOrMarker {
	INSTANCE;

	@Override public double compute(DensityFunction.FunctionContext context) { return 0.0D; }
	@Override public void fillArray(double[] values, DensityFunction.ContextProvider context) {
		Arrays.fill(values, 0.0D);
	}
	@Override public double minValue() { return 0.0D; }
	@Override public double maxValue() { return 0.0D; }
}
