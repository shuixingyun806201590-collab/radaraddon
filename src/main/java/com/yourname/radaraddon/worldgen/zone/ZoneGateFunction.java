package com.yourname.radaraddon.worldgen.zone;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * TERR-0 runtime-only node that {@link ZoneBlendFunction#mapAll} puts under the cache/interpolation markers of one side:
 * where that side's terrain can never reach the result it returns 0 instead of computing (the inner side far outside the
 * zone, the outer side deep inside). Everywhere else it is the argument itself, so values that are used are unchanged.
 * The margin (16 blocks) covers interpolation cells (4 wide) and quart-resolution caches around a block that uses the value.
 * Not registered and not meant to be serialized: it exists only in routers built at run time.
 */
public record ZoneGateFunction(DensityFunction argument, int side, double band) implements DensityFunction {
	public static final int OUTER = 0, INNER = 1;
	static final double MARGIN = 16.0;
	private static final KeyDispatchDataCodec<ZoneGateFunction> CODEC = KeyDispatchDataCodec.of(MapCodec.unit(() -> {
		throw new IllegalStateException("radaraddon zone gate is runtime-only and cannot be decoded");
	}));

	private boolean open(FunctionContext ctx) {
		ZoneDistanceTable s = ZoneTerrain.current();
		if (s == null) return side == OUTER;
		if (side == INNER) return !s.farOutside(ctx.blockX(), ctx.blockZ(), MARGIN);
		return !s.deepInside(ctx.blockX(), ctx.blockZ(), s.band(band), MARGIN);
	}

	@Override
	public double compute(FunctionContext ctx) {
		return open(ctx) ? argument.compute(ctx) : 0.0;
	}

	@Override
	public void fillArray(double[] values, ContextProvider provider) {
		ZoneDistanceTable s = ZoneTerrain.current();
		if (s == null) {
			if (side == OUTER) argument.fillArray(values, provider);
			else java.util.Arrays.fill(values, 0.0);
			return;
		}
		if (values.length == 0) return;
		// as ZoneBlendFunction.fillArray: a whole-open array takes the argument's own path, a whole-closed one is zeros
		FunctionContext first = provider.forIndex(0);
		double d = s.depth(first.blockX(), first.blockZ()), r = ZoneDistanceTable.ARRAY_REACH;
		boolean allOpen, allClosed;
		if (side == INNER) { allOpen = d > -MARGIN + r; allClosed = d < -MARGIN - r; }
		else { double edge = s.band(band) + MARGIN; allOpen = d < edge - r; allClosed = d > edge + r; }
		if (allOpen) argument.fillArray(values, provider);
		else if (allClosed) java.util.Arrays.fill(values, 0.0);
		else provider.fillAllDirectly(values, this);
	}

	@Override
	public DensityFunction mapAll(Visitor visitor) {
		return visitor.apply(new ZoneGateFunction(argument.mapAll(visitor), side, band));
	}

	@Override
	public double minValue() {
		return Math.min(0.0, argument.minValue());
	}

	@Override
	public double maxValue() {
		return Math.max(0.0, argument.maxValue());
	}

	@Override
	public KeyDispatchDataCodec<? extends DensityFunction> codec() {
		return CODEC;
	}
}
