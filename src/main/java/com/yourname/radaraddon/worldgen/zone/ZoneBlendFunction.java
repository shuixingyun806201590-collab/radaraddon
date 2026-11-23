package com.yourname.radaraddon.worldgen.zone;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.Optional;

/**
 * TERR density function {@code radaraddon:zone_blend}, by the signed distance d to the zone polygon (positive inside):
 * <ul>
 * <li>without {@code sea}: outer up to d = -flat, smoothstep to inner over [-flat, flat], inner beyond (used for the
 * offset/factor/jaggedness splines: they switch in the middle of the sea band, where vanilla and amplified barely differ);</li>
 * <li>with {@code sea}: outer up to d = -(flat + band), down to the constant {@code sea} over the next {@code band} blocks,
 * flat sea over [-flat, flat], up to inner over [flat, flat + band] (used for continentalness: the border is a deep-sea band,
 * so only one density is ever computed and there are no double grounds; review 8 2).</li>
 * </ul>
 * A side that is not used returns without being computed (outer exactly as vanilla). No mutable state: the zone is read
 * from {@link ZoneTerrain} at compute time. {@link #mapAll} hands the visitor down both sides and (through
 * {@link ZoneGatingVisitor}) puts a {@link ZoneGateFunction} under every cache/interpolation marker, since the noise chunk
 * fills those for the whole chunk whether or not this function asks.
 */
public record ZoneBlendFunction(DensityFunction outer, DensityFunction inner, double band, double flat, double sea) implements DensityFunction {
	public static final double DEFAULT_BAND = 192, DEFAULT_FLAT = 64;
	public static final MapCodec<ZoneBlendFunction> DATA_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			DensityFunction.HOLDER_HELPER_CODEC.fieldOf("outer").forGetter(ZoneBlendFunction::outer),
			DensityFunction.HOLDER_HELPER_CODEC.fieldOf("inner").forGetter(ZoneBlendFunction::inner),
			Codec.doubleRange(1.0, 4096.0).optionalFieldOf("band", DEFAULT_BAND).forGetter(ZoneBlendFunction::band),
			Codec.doubleRange(1.0, 4096.0).optionalFieldOf("flat", DEFAULT_FLAT).forGetter(ZoneBlendFunction::flat),
			Codec.doubleRange(-1.0, 1.0).optionalFieldOf("sea").forGetter(f -> Double.isNaN(f.sea) ? Optional.empty() : Optional.of(f.sea))
	).apply(i, (o, n, b, f, s) -> new ZoneBlendFunction(o, n, b, f, s.orElse(Double.NaN))));
	public static final KeyDispatchDataCodec<ZoneBlendFunction> CODEC = KeyDispatchDataCodec.of(DATA_CODEC);

	public boolean hasSea() {
		return !Double.isNaN(sea);
	}

	/** Depth below which only outer is used. */
	public double outerEnd() {
		return hasSea() ? -flat : flat;
	}

	/** Depth above which only inner is used. */
	public double innerStart() {
		return hasSea() ? flat : -flat;
	}

	private static double smooth(double s) {
		return s * s * (3.0 - 2.0 * s);
	}

	@Override
	public double compute(FunctionContext ctx) {
		ZoneTerrainShape s = ZoneTerrain.current();
		if (s == null) return outer.compute(ctx);
		double d = s.columnDepth(ctx.blockX(), ctx.blockZ());
		if (!hasSea()) {
			if (d <= -flat) return outer.compute(ctx);
			if (d >= flat) return inner.compute(ctx);
			double t = smooth((d + flat) / (2 * flat)), o = outer.compute(ctx);
			return o + (inner.compute(ctx) - o) * t;
		}
		if (d <= -flat - band) return outer.compute(ctx);
		if (d >= flat + band) return inner.compute(ctx);
		if (d < -flat) {
			double o = outer.compute(ctx);
			return o + (sea - o) * smooth((d + flat + band) / band);
		}
		if (d <= flat) return sea;
		return sea + (inner.compute(ctx) - sea) * smooth((d - flat) / band);
	}

	@Override
	public void fillArray(double[] values, ContextProvider provider) {
		ZoneTerrainShape s = ZoneTerrain.current();
		if (s == null || values.length == 0) {
			outer.fillArray(values, provider);
			return;
		}
		// whole array on one side (judged by its first and last point plus a 32-block reach, review 8 1): that side's own
		// batched, bit-identical path; otherwise point by point
		FunctionContext p = provider.forIndex(0);
		double d0 = s.columnDepth(p.blockX(), p.blockZ());
		p = provider.forIndex(values.length - 1);
		double d1 = s.columnDepth(p.blockX(), p.blockZ()), r = ZoneTerrainShape.ARRAY_REACH;
		double lo = hasSea() ? -flat - band : -flat, hi = hasSea() ? flat + band : flat;
		if (Math.max(d0, d1) < lo - r) outer.fillArray(values, provider);
		else if (Math.min(d0, d1) > hi + r) inner.fillArray(values, provider);
		else provider.fillAllDirectly(values, this);
	}

	@Override
	public DensityFunction mapAll(Visitor visitor) {
		// a blend of a function with itself is that function (without a sea step)
		if (!hasSea() && outer.equals(inner)) return outer.mapAll(visitor);
		return visitor.apply(new ZoneBlendFunction(
				outer.mapAll(new ZoneGatingVisitor(visitor, ZoneGateFunction.OUTER, outerEnd())),
				inner.mapAll(new ZoneGatingVisitor(visitor, ZoneGateFunction.INNER, innerStart())),
				band, flat, sea));
	}

	@Override
	public double minValue() {
		double m = Math.min(outer.minValue(), inner.minValue());
		return hasSea() ? Math.min(m, sea) : m;
	}

	@Override
	public double maxValue() {
		double m = Math.max(outer.maxValue(), inner.maxValue());
		return hasSea() ? Math.max(m, sea) : m;
	}

	@Override
	public KeyDispatchDataCodec<? extends DensityFunction> codec() {
		return CODEC;
	}
}
