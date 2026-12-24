package com.yourname.radaraddon.worldgen.continent;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import com.yourname.radaraddon.worldgen.zone.ZoneFieldConstants;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrain;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.lang.ref.WeakReference;

/**
 * TERR-2 density function {@code radaraddon:continent_field} (card 3.2): wraps one vanilla input (the pack keeps the vanilla cache
 * markers outermost) and rewrites it per point from the zone distance (TERR-1 table) and the continent guide
 * ({@link ContinentShaping}). With no table the input is returned untouched; at d &gt;= {@link ZoneFieldConstants#OUTER} too, so
 * outside the sea band the world is vanilla bit for bit. Role {@code final} adds the local geological features first
 * and reserves the river and lake beds last. Sampling a base column and generating a chunk use the same rule.
 */
public record ContinentField(Role role, DensityFunction input, java.util.Optional<DensityFunction> erosion,
		java.util.Optional<DensityFunction> ridges) implements DensityFunction {
	/** Without the optional inputs (only {@code temperature} uses them: the windswept savanna guard). */
	public ContinentField(Role role, DensityFunction input) {
		this(role, input, java.util.Optional.empty(), java.util.Optional.empty());
	}

	public enum Role implements StringRepresentable {
		CONTINENTS("continents"), EROSION("erosion"), RIDGES("ridges"), OFFSET("offset"), BASE_3D("base_3d"),
		ENTRANCES("entrances"), TEMPERATURE("temperature"), VEGETATION("vegetation"), FINAL("final"), TOP_SLIDE("top_slide");

		public static final Codec<Role> CODEC = StringRepresentable.fromEnum(Role::values);
		private final String name;

		Role(String name) { this.name = name; }

		@Override
		public String getSerializedName() { return name; }
	}

	public static final MapCodec<ContinentField> DATA_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			Role.CODEC.fieldOf("role").forGetter(ContinentField::role),
			DensityFunction.HOLDER_HELPER_CODEC.fieldOf("input").forGetter(ContinentField::input),
			DensityFunction.HOLDER_HELPER_CODEC.optionalFieldOf("erosion").forGetter(ContinentField::erosion),
			DensityFunction.HOLDER_HELPER_CODEC.optionalFieldOf("ridges").forGetter(ContinentField::ridges)
	).apply(i, ContinentField::new));
	public static final KeyDispatchDataCodec<ContinentField> CODEC = KeyDispatchDataCodec.of(DATA_CODEC);

	/** Per-thread scratch: river lookups and a 16-slot column cache for the final density (one noise cell is 4 x 4 columns). */
	private static final class Scratch {
		final double[] r = new double[6];
		final double[][] water = new double[16][6];
		final int[] cx = new int[16], cz = new int[16];
		final double[] rd = new double[16], rw = new double[16], wl = new double[16];
		final boolean[] has = new boolean[16], relief = new boolean[16], valid = new boolean[16];
		private long owner;
		private WeakReference<ZoneDistanceTable> zone = new WeakReference<>(null);
		private WonderLayout layout;
		final WonderColumn[] shapes = new WonderColumn[16];
		Scratch() { java.util.Arrays.setAll(shapes, i -> new WonderColumn()); }
		void prepare(ContinentGuide g, ZoneDistanceTable table) {
			// A bound sampler can change zones while reusing a guide. Never pin a previous world's table.
			if (owner != g.id || !zone.refersTo(table)) {
				java.util.Arrays.fill(valid, false);
				layout = g.version >= 3 ? WonderLayout.forGuide(g) : null;
				owner = g.id;
				zone = new WeakReference<>(table);
			}
		}

		void sample(ContinentGuide g, ZoneDistanceTable table, int x, int z, int slot) {
			cx[slot] = x;
			cz[slot] = z;
			valid[slot] = true;
			has[slot] = relief[slot] = false;
			// Cache empty columns too. The first Y can be outside the relief, in either traversal direction.
			WonderSite site = layout == null ? null : layout.at(x, z, 0);
			if ((site == null && !g.nearWater(x, z)) || table.distance(x, z) > ContinentRegion.INNER) return;
			if (g.version >= 3) {
				has[slot] = g.water(x, z, water[slot]);
				if (site != null) {
					shapes[slot].sample(site, x, z, WonderLayout.bank(has[slot], water[slot]));
					relief[slot] = true;
				}
			} else {
				has[slot] = g.river(x, z, r);
				rd[slot] = r[0]; rw[slot] = r[1]; wl[slot] = r[2];
			}
		}
	}

	private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

	@Override
	public double compute(FunctionContext ctx) {
		double v = input.compute(ctx);
		if (role == Role.FINAL) return carve(v, ctx.blockX(), ctx.blockY(), ctx.blockZ());
		ZoneDistanceTable t = ZoneTerrain.table();
		if (t == null) return v;
		double d = t.distance(ctx.blockX(), ctx.blockZ());
		if (role == Role.CONTINENTS && d >= ZoneFieldConstants.CORE && offshore()) return ZoneFieldConstants.DEEP;
		if (d >= ZoneFieldConstants.OUTER) return v;
		if (role == Role.TOP_SLIDE) return ContinentShaping.topSlide(v, d, ctx.blockY(), ctx.blockX(), ctx.blockZ(), ContinentTerrain.guide());
		return apply(v, d, ctx.blockX(), ctx.blockZ(), ctx);
	}

	@Override
	public void fillArray(double[] values, ContextProvider provider) {
		input.fillArray(values, provider);
		int n = values.length;
		if (n == 0) return;
		if (role == Role.FINAL) {
			ContinentGuide g = ContinentTerrain.guide();
			if (g == null || !g.hasWater()) return;
			ZoneDistanceTable table = ZoneTerrain.table();
			if (table == null) return;
			Scratch s = SCRATCH.get();
			s.prepare(g, table);
			// Neither water nor a relief site touches this cell. Site margins exceed one noise cell.
			FunctionContext a = provider.forIndex(0);
			int ax = a.blockX(), az = a.blockZ();
			FunctionContext b = provider.forIndex(n - 1);
			int bx = b.blockX(), bz = b.blockZ();
			if (Math.abs(ax - bx) <= 16 && Math.abs(az - bz) <= 16 && !g.nearWater(ax, az) && !g.nearWater(bx, bz)
					&& !g.nearWater(ax, bz) && !g.nearWater(bx, az)) {
				if (s.layout == null || s.layout.at(ax, az, 16) == null) return;
			}
			for (int i = 0; i < n; i++) {
				FunctionContext c = provider.forIndex(i);
				values[i] = carve(values[i], c.blockX(), c.blockY(), c.blockZ(), g, table, s);
			}
			return;
		}
		ZoneDistanceTable t = ZoneTerrain.table();
		if (t == null) return;
		FunctionContext first = provider.forIndex(0), last = provider.forIndex(n - 1);
		double reach = ZoneDistanceTable.ARRAY_REACH;
		boolean ocean = role == Role.CONTINENTS && offshore();
		if (!ocean && t.distance(first.blockX(), first.blockZ()) >= ZoneFieldConstants.OUTER + reach
				&& t.distance(last.blockX(), last.blockZ()) >= ZoneFieldConstants.OUTER + reach
				&& Math.abs(first.blockX() - last.blockX()) <= reach && Math.abs(first.blockZ() - last.blockZ()) <= reach) return;
		for (int i = 0; i < n; i++) {
			FunctionContext c = provider.forIndex(i);
			double d = t.distance(c.blockX(), c.blockZ());
			if (ocean && d >= ZoneFieldConstants.CORE) values[i] = ZoneFieldConstants.DEEP;
			else if (d < ZoneFieldConstants.OUTER) values[i] = role == Role.TOP_SLIDE
					? ContinentShaping.topSlide(values[i], d, c.blockY(), c.blockX(), c.blockZ(), ContinentTerrain.guide())
					: apply(values[i], d, c.blockX(), c.blockZ(), c);
		}
	}

	// This graph is private. The regional branch gate and the original
	// router own the return to the island world outside the new ring.
	private static boolean offshore() {
		ContinentGuide guide = ContinentTerrain.guide();
		return guide != null && guide.version >= ContinentGuide.TERRACES;
	}

	private double apply(double v, double d, int x, int z, FunctionContext ctx) {
		ContinentGuide g = ContinentTerrain.guide();
		return switch (role) {
			case CONTINENTS -> ContinentShaping.continents(v, d, x, z, g);
			case EROSION -> ContinentShaping.erosion(v, d, x, z, g);
			case RIDGES -> ContinentShaping.ridges(v, d, x, z, g);
			case OFFSET -> ContinentShaping.offset(v, d, x, z, g, SCRATCH.get().r);
			case BASE_3D -> ContinentShaping.base3d(v, d, x, z, g);
			case ENTRANCES -> ContinentShaping.entrances(v, d, x, z, g);
			case TEMPERATURE -> {
				if (g == null || ContinentShaping.weight(d) <= 0 || erosion.isEmpty() || ridges.isEmpty()) yield ContinentShaping.temperature(v, d, x, z, g);
				yield ContinentShaping.temperature(v, d, x, z, g, erosion.get().compute(ctx), ridges.get().compute(ctx));
			}
			case VEGETATION -> ContinentShaping.vegetation(v, d, x, z, g);
			case FINAL, TOP_SLIDE -> v;
		};
	}

	/** Relief and river carving apply only to the full continent. Water always has the last word. */
	private static double carve(double v, int x, int y, int z) {
		ContinentGuide g = ContinentTerrain.guide();
		if (g == null || !g.hasWater()) return v;
		ZoneDistanceTable table = ZoneTerrain.table();
		if (table == null) return v;
		Scratch s = SCRATCH.get();
		s.prepare(g, table);
		return carve(v, x, y, z, g, table, s);
	}

	private static double carve(double v, int x, int y, int z, ContinentGuide g, ZoneDistanceTable table, Scratch s) {
		int slot = (x & 3) | ((z & 3) << 2);
		if (!s.valid[slot] || s.cx[slot] != x || s.cz[slot] != z) s.sample(g, table, x, z, slot);
		if (s.relief[slot] && y >= WonderColumn.FLOOR && y <= WonderColumn.CEILING) v = s.shapes[slot].union(v, y);
		if (!s.has[slot]) return v;
		if (g.version >= 3) return ContinentShaping.finalWaterDensity(v, y, s.water[slot]);
		return ContinentShaping.finalDensity(v, y, s.rd[slot], s.rw[slot], s.wl[slot]);
	}

	@Override
	public DensityFunction mapAll(Visitor visitor) {
		return visitor.apply(new ContinentField(role, input.mapAll(visitor), erosion.map(f -> f.mapAll(visitor)), ridges.map(f -> f.mapAll(visitor))));
	}

	@Override
	public double minValue() {
		double lo = input.minValue();
		return switch (role) {
			case CONTINENTS -> Math.min(Math.min(lo, ZoneFieldConstants.DEEP), -0.75 + ContinentShaping.CONT_KEEP * Math.min(lo, 0));
			case EROSION, RIDGES -> Math.min(lo, -1.0);
			case OFFSET -> Math.min(lo, -1.0);
			case BASE_3D, ENTRANCES -> lo;
			case TOP_SLIDE -> Math.min(lo, 0);
			case TEMPERATURE, VEGETATION -> Math.min(lo, -1.0) - 1.0;
			case FINAL -> Math.min(lo, -1.0);
		};
	}

	@Override
	public double maxValue() {
		double hi = input.maxValue();
		return switch (role) {
			case CONTINENTS -> Math.max(Math.max(hi, ZoneFieldConstants.LAND_MAX), 0.5 + ContinentShaping.CONT_KEEP * Math.max(hi, 0));
			case EROSION, RIDGES -> Math.max(hi, 1.0);
			case OFFSET -> Math.max(hi, 1.5) + 0.3;
			case BASE_3D -> hi;
			case TOP_SLIDE -> Math.max(hi, 1);
			case ENTRANCES -> Math.max(hi, ContinentShaping.ENTRANCE_SHUT);
			case TEMPERATURE, VEGETATION -> Math.max(hi, 1.0) + 1.0;
			case FINAL -> Math.max(hi, 0.5);
		};
	}

	@Override
	public KeyDispatchDataCodec<? extends DensityFunction> codec() {
		return CODEC;
	}
}

