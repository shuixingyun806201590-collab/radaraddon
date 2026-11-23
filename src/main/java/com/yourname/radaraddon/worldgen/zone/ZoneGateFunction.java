package com.yourname.radaraddon.worldgen.zone;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * TERR runtime-only node that {@link ZoneBlendFunction#mapAll} puts under the cache/interpolation markers of one side:
 * where that side can never reach the result it returns 0 instead of computing. {@code edge} is the depth where the side
 * stops being used: inner is open for depth > edge - margin, outer for depth < edge + margin. Everywhere else it is the argument itself, so values that are used are unchanged.
 * The margin (16 blocks) covers interpolation cells (4 wide) and quart-resolution caches around a block that uses the value.
 * Not registered and not meant to be serialized: it exists only in routers built at run time.
 */
public record ZoneGateFunction(DensityFunction argument, int side, double edge) implements DensityFunction {
	public static final int OUTER = 0, INNER = 1;
	static final double MARGIN = 16.0;
	private static final KeyDispatchDataCodec<ZoneGateFunction> CODEC = KeyDispatchDataCodec.of(MapCodec.unit(() -> {
		throw new IllegalStateException("radaraddon zone gate is runtime-only and cannot be decoded");
	}));

	private boolean open(double d) {
		return side == INNER ? d > edge - MARGIN : d < edge + MARGIN;
	}

	private boolean open(FunctionContext ctx) {
		ZoneTerrainShape s = ZoneTerrain.current();
		if (s == null) return side == OUTER;
		return open(s.columnDepth(ctx.blockX(), ctx.blockZ()));
	}

	@Override
	public double compute(FunctionContext ctx) {
		return open(ctx) ? argument.compute(ctx) : 0.0;
	}

	@Override
	public void fillArray(double[] values, ContextProvider provider) {
		ZoneTerrainShape s = ZoneTerrain.current();
		if (s == null) {
			if (side == OUTER) argument.fillArray(values, provider);
			else java.util.Arrays.fill(values, 0.0);
			return;
		}
		if (values.length == 0) return;
		// as ZoneBlendFunction.fillArray: first and last point with a 32-block reach decide a whole-open / whole-closed array
		FunctionContext p = provider.forIndex(0);
		double d0 = s.columnDepth(p.blockX(), p.blockZ());
		p = provider.forIndex(values.length - 1);
		double d1 = s.columnDepth(p.blockX(), p.blockZ()), r = ZoneTerrainShape.ARRAY_REACH;
		double lo = Math.min(d0, d1) - r, hi = Math.max(d0, d1) + r;
		boolean allOpen = side == INNER ? lo > edge - MARGIN : hi < edge + MARGIN;
		boolean allClosed = side == INNER ? hi < edge - MARGIN : lo > edge + MARGIN;
		if (allOpen) argument.fillArray(values, provider);
		else if (allClosed) java.util.Arrays.fill(values, 0.0);
		else provider.fillAllDirectly(values, this);
	}

	@Override
	public DensityFunction mapAll(Visitor visitor) {
		return visitor.apply(new ZoneGateFunction(argument.mapAll(visitor), side, edge));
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
