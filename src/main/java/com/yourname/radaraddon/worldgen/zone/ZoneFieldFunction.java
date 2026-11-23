package com.yourname.radaraddon.worldgen.zone;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * TERR-1 density function {@code radaraddon:zone_field} (card 3.3): wraps vanilla {@code overworld/continents} or
 * {@code overworld/erosion}, and (card v2) {@code overworld/offset} (the pack keeps the vanilla cache markers outermost). The input is computed first; then, by the point's
 * signed distance d to the zone border ({@link ZoneTerrain#table()}), the value is rewritten per point — continentalness pressed
 * to deep ocean across the 512-block sea band and lifted inland inside, erosion raised inside, the offset lifted a little inside. At d &gt;= {@link
 * ZoneFieldConstants#OUTER} (and with no zone) the input value is returned untouched: outside the band the world is vanilla bit
 * for bit. Only one set of splines and one router ever runs, so each column has one density and the biome lookup reads the same
 * values as the terrain.
 */
public record ZoneFieldFunction(Role role, DensityFunction input) implements DensityFunction {
	public enum Role implements StringRepresentable {
		CONTINENTS("continents"), EROSION("erosion"), OFFSET("offset");

		public static final Codec<Role> CODEC = StringRepresentable.fromEnum(Role::values);
		private final String name;

		Role(String name) { this.name = name; }

		@Override
		public String getSerializedName() { return name; }
	}

	public static final MapCodec<ZoneFieldFunction> DATA_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			Role.CODEC.fieldOf("role").forGetter(ZoneFieldFunction::role),
			DensityFunction.HOLDER_HELPER_CODEC.fieldOf("input").forGetter(ZoneFieldFunction::input)
	).apply(i, ZoneFieldFunction::new));
	public static final KeyDispatchDataCodec<ZoneFieldFunction> CODEC = KeyDispatchDataCodec.of(DATA_CODEC);

	@Override
	public double compute(FunctionContext ctx) {
		double v = input.compute(ctx);
		ZoneDistanceTable t = ZoneTerrain.table();
		if (t == null) return v;
		double d = t.distance(ctx.blockX(), ctx.blockZ());
		if (d >= ZoneFieldConstants.OUTER) return v;
		return apply(v, d);
	}

	@Override
	public void fillArray(double[] values, ContextProvider provider) {
		input.fillArray(values, provider);
		ZoneDistanceTable t = ZoneTerrain.table();
		int n = values.length;
		if (t == null || n == 0) return;
		// both ends outside the band and the array short enough that nothing between can reach it: leave the input as it is
		FunctionContext first = provider.forIndex(0), last = provider.forIndex(n - 1);
		double reach = ZoneDistanceTable.ARRAY_REACH;
		if (t.distance(first.blockX(), first.blockZ()) >= ZoneFieldConstants.OUTER + reach
				&& t.distance(last.blockX(), last.blockZ()) >= ZoneFieldConstants.OUTER + reach
				&& Math.abs(first.blockX() - last.blockX()) <= reach && Math.abs(first.blockZ() - last.blockZ()) <= reach) return;
		for (int i = 0; i < n; i++) {
			FunctionContext c = provider.forIndex(i);
			double d = t.distance(c.blockX(), c.blockZ());
			if (d < ZoneFieldConstants.OUTER) values[i] = apply(values[i], d);
		}
	}

	private double apply(double v, double d) {
		return switch (role) {
			case CONTINENTS -> ZoneFieldConstants.continents(v, d);
			case EROSION -> ZoneFieldConstants.erosion(v, d);
			case OFFSET -> ZoneFieldConstants.offset(v, d);
		};
	}

	@Override
	public DensityFunction mapAll(Visitor visitor) {
		return visitor.apply(new ZoneFieldFunction(role, input.mapAll(visitor)));
	}

	@Override
	public double minValue() {
		double lo = input.minValue();
		return switch (role) {
			case CONTINENTS -> Math.min(lo, Math.min(ZoneFieldConstants.DEEP, ZoneFieldConstants.LAND_MIN));
			case EROSION -> Math.min(lo, ZoneFieldConstants.ERO_MIN);
			case OFFSET -> lo;
		};
	}

	@Override
	public double maxValue() {
		double hi = input.maxValue();
		return switch (role) {
			case CONTINENTS -> Math.max(hi, ZoneFieldConstants.LAND_MAX);
			case EROSION -> Math.max(hi, ZoneFieldConstants.ERO_MAX);
			case OFFSET -> hi + ZoneFieldConstants.LIFT;
		};
	}

	@Override
	public KeyDispatchDataCodec<? extends DensityFunction> codec() {
		return CODEC;
	}
}
