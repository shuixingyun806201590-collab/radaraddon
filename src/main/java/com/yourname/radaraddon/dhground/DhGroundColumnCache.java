package com.yourname.radaraddon.dhground;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/**
 * Server speed (user 11-23: "by better technique, not by lower settings"): the generator's two-dimensional parts (marked
 * flat_cache / cache_2d: continents, erosion, ridges and the splines over them, the same at every height of a column) worked
 * out once a column, as vanilla's NoiseChunk does when it makes a chunk. Asked a point at a time (DhGroundMaker halves a
 * column, nine or so heights), they were worked out anew for every height. The same values exactly: a column's last answer is
 * kept, per thread. Never serialised (codec: the wrapped one's).
 */
public final class DhGroundColumnCache implements DensityFunction {
	private final DensityFunction wrapped;
	/** {x, z, value, set} for this thread. */
	private final ThreadLocal<double[]> last = ThreadLocal.withInitial(() -> new double[4]);

	public DhGroundColumnCache(DensityFunction wrapped) {
		this.wrapped = wrapped;
	}

	/** `f` with every two-dimensional cache marker in it worked out once a column. */
	public static DensityFunction wrap(DensityFunction f) {
		return f.mapAll(g -> g instanceof DensityFunctions.MarkerOrMarked m && column(m) ? new DhGroundColumnCache(m.wrapped()) : g);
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
