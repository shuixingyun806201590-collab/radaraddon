package com.yourname.radaraddon.dhground;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/**
 * Server speed (user 11-23: "by better technique, not by lower settings"): the generator's two-dimensional parts (marked
 * flat_cache / cache_2d: continents, erosion, ridges and the splines over them, the same at every height of a column) worked
 * out once a column, as vanilla's NoiseChunk does when it makes a chunk. Asked a point at a time (DhGroundMaker halves a
 * column, nine or so heights), they were worked out anew for every height. A column's last answer is kept, per thread.
 * Never serialised (codec: the wrapped one's).
 * <p>
 * The same values only if the part wrapped does not change with y (Fable review 11-23): the value kept is the one for the y
 * the column was first asked at. Vanilla's flat_cache / cache_2d parts are so; a data pack or mod could put something into
 * one that is not. So each part is tried before it is wrapped ({@link #wrap}: 16 columns, two heights each; any difference
 * and it is left as it was, said once in the log), and verifyColumnCache proves whole tiles the same.
 */
public final class DhGroundColumnCache implements DensityFunction {
	private final DensityFunction wrapped;
	/** {x, z, value, set} for this thread. */
	private final ThreadLocal<double[]> last = ThreadLocal.withInitial(() -> new double[4]);

	public DhGroundColumnCache(DensityFunction wrapped) {
		this.wrapped = wrapped;
	}

	/** `f` with every two-dimensional cache marker in it worked out once a column, if it really is the same at every height (y from minY to maxY). */
	public static DensityFunction wrap(DensityFunction f, int minY, int maxY) {
		return f.mapAll(g -> g instanceof DensityFunctions.MarkerOrMarked m && column(m) && flat(m.wrapped(), minY, maxY) ? new DhGroundColumnCache(m.wrapped()) : g);
	}

	/**
	 * Fable 11-24 (a biome ask 135 us: the climate sampler's six functions each work out continents, erosion and ridges again,
	 * vanilla's NoiseChunk caches them once a column): `fs` wrapped with one cache a two-dimensional part, shared among them
	 * where the parts are the same (density functions are records: equal by their parts), so a column's continents are
	 * worked out once for all six. Each part tried as in {@link #wrap}.
	 */
	public static DensityFunction[] wrapShared(DensityFunction[] fs, int minY, int maxY) {
		java.util.Map<DensityFunction, DensityFunction> shared = new java.util.HashMap<>();
		DensityFunction[] out = new DensityFunction[fs.length];
		for (int i = 0; i < fs.length; i++) {
			out[i] = fs[i].mapAll(g -> {
				if (!(g instanceof DensityFunctions.MarkerOrMarked m) || !column(m)) return g;
				DensityFunction inner = m.wrapped();
				DensityFunction had = shared.get(inner);
				if (had != null) return had;
				DensityFunction made = flat(inner, minY, maxY) ? new DhGroundColumnCache(inner) : g;
				shared.put(inner, made);
				return made;
			});
		}
		return out;
	}

	/** 16 columns spread wide, each at two heights: the same? (a part that is not: left alone, said once) */
	private static boolean flat(DensityFunction part, int minY, int maxY) {
		// A finite probe can entirely miss the campaign polygon or a narrow river. These registered roles are known to
		// depend on y inside it, even when all sixteen outside probes happen to agree. Never turn them into a 2-D cache.
		boolean[] vertical = {false};
		part.mapAll(f -> {
			// The original branch can be flat at every probe while the continent branch varies with y. Keep caches inside
			// each branch, but never infer that a marker around the whole regional choice is two-dimensional.
			if (f instanceof com.yourname.radaraddon.worldgen.continent.ContinentRegionDensity) vertical[0] = true;
			if (f instanceof com.yourname.radaraddon.worldgen.continent.ContinentField c) {
				vertical[0] |= switch (c.role()) {
					case FINAL, TOP_SLIDE, BASE_3D, ENTRANCES -> true;
					default -> false;
				};
			}
			return f;
		});
		if (vertical[0]) return false;
		for (int k = 0; k < 16; k++) {
			int x = (k * 7919 % 64 - 32) * 997, z = (k * 104729 % 64 - 32) * 1013;
			double a = part.compute(new SinglePointContext(x, minY + 8, z)), b = part.compute(new SinglePointContext(x, maxY - 8, z));
			if (Double.compare(a, b) != 0) {
				com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[DhGround] a two-dimensional cache part of the terrain changes with height (a data pack or mod?): not cached, asked at every height as before");
				return false;
			}
		}
		return true;
	}

	private static boolean column(DensityFunctions.MarkerOrMarked m) {
		Object type = m.type();
		String name = type instanceof StringRepresentable s ? s.getSerializedName() : String.valueOf(type);
		return "flat_cache".equals(name) || "cache_2d".equals(name);
	}

	@Override
	public double compute(FunctionContext context) {
		double[] at = last.get();
		int x = context.blockX(), z = context.blockZ();
		if (at[3] != 0 && at[0] == x && at[1] == z) return at[2];
		double v = wrapped.compute(context);
		at[0] = x;
		at[1] = z;
		at[2] = v;
		at[3] = 1;
		return v;
	}

	@Override
	public void fillArray(double[] out, ContextProvider provider) {
		provider.fillAllDirectly(out, this);
	}

	@Override
	public DensityFunction mapAll(Visitor visitor) {
		return visitor.apply(new DhGroundColumnCache(wrapped.mapAll(visitor)));
	}

	@Override
	public double minValue() {
		return wrapped.minValue();
	}

	@Override
	public double maxValue() {
		return wrapped.maxValue();
	}

	@Override
	@SuppressWarnings("unchecked")
	public KeyDispatchDataCodec<? extends DensityFunction> codec() {
		return wrapped.codec();
	}
}

