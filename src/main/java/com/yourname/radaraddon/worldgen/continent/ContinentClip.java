package com.yourname.radaraddon.worldgen.continent;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import com.yourname.radaraddon.worldgen.zone.ZoneFieldConstants;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrain;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * TERR-2 (card 3.6) {@code radaraddon:continent_clip}: column ceiling, placed inside {@code interpolated} (the interpolator
 * evaluates its argument at every cell corner of the column, so a test outside it saves nothing). Above a conservative ceiling
 * the input is not computed and {@code clipped} is returned.
 * <p>The ceiling: vanilla {@code sloped_cheese = 4 qn((depth + jaggedness hn(jagged)) factor) + base_3d}, {@code depth = 1.5 -
 * (y + 64) / 128 + offset}; a block is solid only where sloped_cheese &gt; 0 (both range_choice branches and the slides keep the
 * sign). So with B a bound on |base_3d| the ground is below {@code 128 (1.5 + offset + jaggedness hn(jagged) + B / factor) - 64}.
 * B is {@link #B3D_BOUND} (2.0; 9 million samples on three seeds stayed within 1.13) scaled like the pack scales the 3D noise.
 * A corner is clipped only {@link #MARGIN} blocks above that: the cells around it (8 high, 4 wide) are air both ways, and the
 * structure beard (within about 12 blocks of a piece standing on the ground) is not affected.
 * <p>Only inside the zone and its sea band (signed distance &lt; OUTER): outside it returns the input untouched, so the world stays
 * vanilla bit for bit. {@code -Dradaraddon.continentClip=false} turns it off (for the on/off block comparison).
 */
public record ContinentClip(DensityFunction input, DensityFunction offset, DensityFunction factor, DensityFunction jaggedness,
		DensityFunction jagged, double clipped) implements DensityFunction {
	public static final double B3D_BOUND = 2.0, MARGIN = 24.0, FACTOR_MIN = 0.05;
	/** Off with {@code -Dradaraddon.continentClip=false}; volatile so a test driver can alternate it between timing rounds. */
	public static volatile boolean ON = !"false".equals(System.getProperty("radaraddon.continentClip"));

	public static final MapCodec<ContinentClip> DATA_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			DensityFunction.HOLDER_HELPER_CODEC.fieldOf("input").forGetter(ContinentClip::input),
			DensityFunction.HOLDER_HELPER_CODEC.fieldOf("offset").forGetter(ContinentClip::offset),
			DensityFunction.HOLDER_HELPER_CODEC.fieldOf("factor").forGetter(ContinentClip::factor),
			DensityFunction.HOLDER_HELPER_CODEC.fieldOf("jaggedness").forGetter(ContinentClip::jaggedness),
			DensityFunction.HOLDER_HELPER_CODEC.fieldOf("jagged").forGetter(ContinentClip::jagged),
			Codec.DOUBLE.fieldOf("clipped").forGetter(ContinentClip::clipped)
	).apply(i, ContinentClip::new));
	public static final KeyDispatchDataCodec<ContinentClip> CODEC = KeyDispatchDataCodec.of(DATA_CODEC);

	/** The column's clip height (blocks), or +infinity when this column is not clipped. */
	double ceiling(FunctionContext c) {
		if (!ON) return Double.POSITIVE_INFINITY;
		ZoneDistanceTable t = ZoneTerrain.table();
		ContinentGuide g = ContinentTerrain.guide();
		if (t == null || g == null) return Double.POSITIVE_INFINITY;
		double d = t.distance(c.blockX(), c.blockZ());
		if (d >= ZoneFieldConstants.OUTER) return Double.POSITIVE_INFINITY;
		double fac = factor.compute(c);
		if (!(fac > FACTOR_MIN)) return Double.POSITIVE_INFINITY;
		double jn = jagged.compute(c), hn = jn < 0 ? jn * 0.5 : jn;
		double jag = Math.max(0, jaggedness.compute(c)) * Math.max(0, hn);
		double k = ContinentShaping.weight(d) * ContinentShaping.smoothstep(ContinentShaping.LAND_FADE_FROM, ContinentShaping.LAND_FADE_TO, g.coast(c.blockX(), c.blockZ()));
		double b = B3D_BOUND * (1 - ContinentShaping.B3D_CUT * k);
		return 128.0 * (1.5 + offset.compute(c) + jag + b / fac) - 64.0 + MARGIN;
	}

	@Override
	public double compute(FunctionContext c) {
		if (c.blockY() > ceiling(c)) return clipped;
		return input.compute(c);
	}

	@Override
	public void fillArray(double[] values, ContextProvider provider) {
		int n = values.length;
		if (n == 0) return;
		// the interpolator fills one corner column at a time (same x, z; y rising with the index)
		FunctionContext first = provider.forIndex(0);
		int x0 = first.blockX(), z0 = first.blockZ();
		FunctionContext last = provider.forIndex(n - 1);
		if (last.blockX() != x0 || last.blockZ() != z0) {
			for (int i = 0; i < n; i++) values[i] = compute(provider.forIndex(i));
			return;
		}
		double cap = ceiling(provider.forIndex(0));
		if (last.blockY() <= cap) { input.fillArray(values, provider); return; }
		// y rises with the index: the unclipped part is a prefix; fill it as one array (vanilla's array path), the rest is constant
		int k = 0;
		while (k < n && provider.forIndex(k).blockY() <= cap) k++;
		if (k > 0) {
			double[] head = new double[k];
			input.fillArray(head, new ContextProvider() {
				@Override
				public FunctionContext forIndex(int i) { return provider.forIndex(i); }

				@Override
				public void fillAllDirectly(double[] a, DensityFunction f) {
					for (int i = 0; i < a.length; i++) a[i] = f.compute(provider.forIndex(i));
				}
			});
			System.arraycopy(head, 0, values, 0, k);
		}
		for (int i = k; i < n; i++) values[i] = clipped;
	}

	@Override
	public DensityFunction mapAll(Visitor visitor) {
		return visitor.apply(new ContinentClip(input.mapAll(visitor), offset.mapAll(visitor), factor.mapAll(visitor),
				jaggedness.mapAll(visitor), jagged.mapAll(visitor), clipped));
	}

	@Override
	public double minValue() { return Math.min(input.minValue(), clipped); }

	@Override
	public double maxValue() { return Math.max(input.maxValue(), clipped); }

	@Override
	public KeyDispatchDataCodec<? extends DensityFunction> codec() { return CODEC; }
}
