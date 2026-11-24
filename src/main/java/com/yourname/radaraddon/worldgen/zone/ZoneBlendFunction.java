package com.yourname.radaraddon.worldgen.zone;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * TERR-0 density function {@code radaraddon:zone_blend}: outer terrain outside the zone, inner terrain inside, smoothstep
 * blend across the band. t = 0 computes only {@code outer} and returns it untouched (vanilla bit for bit); t = 1 only
 * {@code inner}. No mutable state: the zone is read from {@link ZoneTerrain} at compute time.
 * <p>{@link #mapAll} hands the visitor down both sides (so the noise chunk still builds its caches and interpolators), and
 * (through {@link ZoneGatingVisitor}) puts a {@link ZoneGateFunction} right under every cache/interpolation marker: the noise chunk fills those for the whole
 * chunk whether or not this function asks, so without the gate every chunk would pay for both terrains.
 */
public record ZoneBlendFunction(DensityFunction outer, DensityFunction inner, double band) implements DensityFunction {
	public static final MapCodec<ZoneBlendFunction> DATA_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			DensityFunction.HOLDER_HELPER_CODEC.fieldOf("outer").forGetter(ZoneBlendFunction::outer),
			DensityFunction.HOLDER_HELPER_CODEC.fieldOf("inner").forGetter(ZoneBlendFunction::inner),
			Codec.doubleRange(1.0, 4096.0).optionalFieldOf("band", ZoneDistanceTable.DEFAULT_BAND).forGetter(ZoneBlendFunction::band)
	).apply(i, ZoneBlendFunction::new));
	public static final KeyDispatchDataCodec<ZoneBlendFunction> CODEC = KeyDispatchDataCodec.of(DATA_CODEC);

	@Override
	public double compute(FunctionContext ctx) {
		ZoneDistanceTable s = ZoneTerrain.current();
		if (s == null) return outer.compute(ctx);
		double t = s.weight(ctx.blockX(), ctx.blockZ(), s.band(band));
		if (t <= 0.0) return outer.compute(ctx);
		if (t >= 1.0) return inner.compute(ctx);
		double o = outer.compute(ctx);
		return o + (inner.compute(ctx) - o) * t;
	}

	@Override
	public void fillArray(double[] values, ContextProvider provider) {
		ZoneDistanceTable s = ZoneTerrain.current();
		if (s == null || values.length == 0) {
			outer.fillArray(values, provider);
			return;
		}
		// One array never spans more than a chunk (vanilla: one cell or one column); judge it by its first point with a
		// 32-block reach so a whole-outside or whole-inside array takes the side's own (batched, bit-identical) path.
		FunctionContext first = provider.forIndex(0);
		double d = s.depth(first.blockX(), first.blockZ());
		if (d < -ZoneDistanceTable.ARRAY_REACH) outer.fillArray(values, provider);
		else if (d > s.band(band) + ZoneDistanceTable.ARRAY_REACH) inner.fillArray(values, provider);
		else provider.fillAllDirectly(values, this);
	}

	@Override
	public DensityFunction mapAll(Visitor visitor) {
		// a blend of a function with itself is that function: drop the wrapper (12 of the sample's 15 router entries are the
		// same in amplified), so the noise chunk neither maps nor fills a second copy
		if (outer.equals(inner)) return outer.mapAll(visitor);
		return visitor.apply(new ZoneBlendFunction(
				outer.mapAll(new ZoneGatingVisitor(visitor, ZoneGateFunction.OUTER, band)),
				inner.mapAll(new ZoneGatingVisitor(visitor, ZoneGateFunction.INNER, band)),
				band));
	}

	@Override
	public double minValue() {
		return Math.min(outer.minValue(), inner.minValue());
	}

	@Override
	public double maxValue() {
		return Math.max(outer.maxValue(), inner.maxValue());
	}

	@Override
	public KeyDispatchDataCodec<? extends DensityFunction> codec() {
		return CODEC;
	}
}
