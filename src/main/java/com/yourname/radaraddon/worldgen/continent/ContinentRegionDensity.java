package com.yourname.radaraddon.worldgen.continent;

import com.mojang.serialization.MapCodec;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldScope;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Objects;

/**
 * An instance-local runtime router entry. Both endpoint graphs retain their normal visitor traversal and interpolation.
 * Scalar climate/aquifer values and INITIAL blend normally. FINAL uses a monotone height profile within the transition
 * because directly blending two cave-bearing final-density graphs can create a new exposed floating shell. Keeping the
 * preliminary INITIAL field cheap prevents aquifer neighbourhood probes from recursively requesting hundreds of native
 * height pairs for a small patch of final terrain.
 *
 * <p>Not a registered data-pack type. The generator's original settings holder remains its serialized value; attempting
 * to decode this runtime-only node fails rather than silently constructing a sampler against another world.
 */
public record ContinentRegionDensity(DensityFunction original, DensityFunction continent,
		ContinentTransitionSampler sampler, Mode mode) implements DensityFunction {
	public enum Mode { SCALAR, FINAL, INITIAL }

	private static final KeyDispatchDataCodec<ContinentRegionDensity> CODEC = KeyDispatchDataCodec.of(MapCodec.unit(() -> {
		throw new IllegalStateException("Regional continent density is runtime-only and cannot be decoded");
	}));
	// Vanilla noise cells are at most 16 blocks across; this also covers quart caches and distance-table rounding.
	private static final double MARKER_MARGIN = 32.0;

	public ContinentRegionDensity {
		Objects.requireNonNull(original, "original density");
		Objects.requireNonNull(continent, "continent density");
		Objects.requireNonNull(sampler, "transition sampler");
		Objects.requireNonNull(mode, "regional density mode");
	}

	/** Worker review accepts only these two exact runtime node types tied to its captured world. */
	public static boolean belongsTo(DensityFunction function,
			com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot snapshot) {
		if (snapshot == null || !snapshot.isCurrent()) return false;
		if (function instanceof ContinentRegionDensity regional) return regional.sampler.snapshot() == snapshot;
		return function instanceof BranchGate gate && gate.sampler.snapshot() == snapshot;
	}

	@Override
	public double compute(FunctionContext ctx) {
		double weight = sampler.weightAt(ctx.blockX(), ctx.blockZ());
		double value;
		if (weight <= 0.0) value = original.compute(ctx);
		else if (weight >= 1.0) {
			sampler.requireCurrent();
			value = sampler.snapshot().sampleBound(continent, ctx, DensityFunction::compute);
			if (mode == Mode.FINAL && sampler.ocean() != null) {
				ContinentShaping.Bed bed = sampler.ocean().at(ctx.blockX(), ctx.blockZ());
				if (bed != null) value = bed.density(value, ctx.blockY());
			}
		} else if (mode == Mode.FINAL) {
			double height = sampler.height(ctx.blockX(), ctx.blockZ());
			value = Math.max(-1.0, Math.min(1.0, (height + .5 - ctx.blockY()) * .125));
		} else {
			double outside = original.compute(ctx);
			sampler.requireCurrent();
			value = outside + (sampler.snapshot().sampleBound(continent, ctx, DensityFunction::compute) - outside) * weight;
		}
		sampler.requireCurrent();
		return value;
	}

	@Override
	public void fillArray(double[] values, ContextProvider provider) {
		sampler.requireCurrent();
		if (values.length == 0) return;
		int side = uniformSide(values.length, provider);
		if (side == 0) original.fillArray(values, provider);
		else if (side == 1) {
			try (TerrainWorldScope ignored = sampler.bind()) { continent.fillArray(values, provider); }
			if (mode == Mode.FINAL && sampler.ocean() != null) sampler.ocean().shape(values, provider);
		} else provider.fillAllDirectly(values, this);
		sampler.requireCurrent();
	}

	/** Preserve each endpoint's own batch path; do not assume an arbitrary ContextProvider fits in one chunk. */
	private int uniformSide(int length, ContextProvider provider) {
		int side = -1, lastX = 0, lastZ = 0;
		double weight = 0;
		for (int i = 0; i < length; i++) {
			FunctionContext c = provider.forIndex(i);
			if (i == 0 || c.blockX() != lastX || c.blockZ() != lastZ) {
				lastX = c.blockX(); lastZ = c.blockZ();
				weight = sampler.weightAt(lastX, lastZ);
			}
			int current = weight <= 0 ? 0 : weight >= 1 ? 1 : -1;
			if (current < 0 || (i != 0 && current != side)) return -1;
			side = current;
		}
		return side;
	}

	@Override
	public DensityFunction mapAll(Visitor visitor) {
		try (TerrainWorldScope ignored = sampler.bind()) {
			DensityFunction result = visitor.apply(new ContinentRegionDensity(
					original.mapAll(new MarkerVisitor(visitor, false, sampler)),
					continent.mapAll(new MarkerVisitor(visitor, true, sampler)), sampler, mode));
			sampler.requireCurrent();
			return result;
		}
	}

	@Override public double minValue() {
		double min = Math.min(original.minValue(), continent.minValue());
		return mode == Mode.FINAL ? Math.min(-1.0, min) : min;
	}
	@Override public double maxValue() {
		double max = Math.max(original.maxValue(), continent.maxValue());
		return mode == Mode.FINAL ? Math.max(1.0, max) : max;
	}
	@Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return CODEC; }

	/**
	 * NoiseChunk fills marker inputs even when the enclosing branch is unused. Keep those inputs bound to this world and
	 * skip the irrelevant side beyond a conservative interpolation margin. Forward visitNoise: RandomState needs it to bind
	 * normal noise parameters, and forwarding apply alone would leave those noises uninitialized.
	 */
	// Vanilla 1.20.1 passes this::wrap from NoiseChunk. That visitor already interns each
	// transformed node, but only *after* mapAll rebuilt the whole subtree. RandomState
	// interns the original gates. Reuse only an identical gate's completed transform
	// within one side of one traversal. Never retain mutable caches across chunks,
	// threads or snapshots. Arbitrary visitors (including RandomState itself) must
	// still see every child, in order.
	private static final class MarkerVisitor implements BranchGate.ChunkMapping {
		private final Visitor visitor;
		private final boolean inner;
		private final ContinentTransitionSampler sampler;
		private final boolean chunk;
		private IdentityHashMap<BranchGate, DensityFunction> mapped;

		MarkerVisitor(Visitor visitor, boolean inner, ContinentTransitionSampler sampler) {
			this.visitor = visitor;
			this.inner = inner;
			this.sampler = sampler;
			Class<?> type = visitor.getClass();
			chunk = type.isHidden() && type.isSynthetic() && type.getNestHost() == NoiseChunk.class;
		}

		@Override public IdentityHashMap<BranchGate, DensityFunction> memo() {
			if (!chunk) return null;
			if (mapped == null) mapped = new IdentityHashMap<>(16);
			return mapped;
		}

		@Override public DensityFunction apply(DensityFunction function) {
			if (function instanceof DensityFunctions.MarkerOrMarked marker && !(marker.wrapped() instanceof BranchGate)) {
				DensityFunction argument = new BranchGate(marker.wrapped(), inner, sampler);
				Object type = marker.type();
				String name = type instanceof StringRepresentable s ? s.getSerializedName() : "";
				function = switch (name) {
					case "interpolated" -> DensityFunctions.interpolated(argument);
					case "flat_cache" -> DensityFunctions.flatCache(argument);
					case "cache_2d" -> DensityFunctions.cache2d(argument);
					case "cache_once" -> DensityFunctions.cacheOnce(argument);
					case "cache_all_in_cell" -> DensityFunctions.cacheAllInCell(argument);
					default -> function;
				};
			}
			return visitor.apply(function);
		}
		@Override public NoiseHolder visitNoise(NoiseHolder noise) { return visitor.visitNoise(noise); }
	}

	/** Structural keys in NoiseChunk.wrapped recur inside parent markers. Keep record equality and
	 * the exact record hash formula, but walk an immutable subtree at most once per gate per worker. */
	private static final class BranchGate implements DensityFunction {
		private interface ChunkMapping extends Visitor {
			java.util.IdentityHashMap<BranchGate, DensityFunction> memo();
		}

		private final DensityFunction argument;
		private final boolean inner;
		private final ContinentTransitionSampler sampler;
		private int hash; // Benign race: zero means recompute, only deterministic nonzero values are reused.

		private BranchGate(DensityFunction argument, boolean inner, ContinentTransitionSampler sampler) {
			this.argument = argument;
			this.inner = inner;
			this.sampler = sampler;
		}

		@Override public boolean equals(Object other) {
			return this == other || other instanceof BranchGate gate && inner == gate.inner
					&& sampler == gate.sampler && argument.equals(gate.argument);
		}

		@Override public int hashCode() {
			int value = hash;
			if (value == 0) {
				value = (argument.hashCode() * 31 + Boolean.hashCode(inner)) * 31 + sampler.hashCode();
				hash = value;
			}
			return value;
		}

		private static final KeyDispatchDataCodec<BranchGate> CODEC = KeyDispatchDataCodec.of(MapCodec.unit(() -> {
			throw new IllegalStateException("Regional continent marker gate is runtime-only and cannot be decoded");
		}));

		private boolean open(FunctionContext ctx) {
			sampler.requireCurrent();
			double distance = sampler.snapshot().sea().distance(ctx.blockX(), ctx.blockZ());
			return inner ? distance < ContinentRegion.OUTER + MARKER_MARGIN : distance > ContinentRegion.INNER - MARKER_MARGIN;
		}
		@Override public double compute(FunctionContext ctx) {
			if (!open(ctx)) return 0.0;
			try (TerrainWorldScope ignored = sampler.bind()) {
				double value = argument.compute(ctx);
				sampler.requireCurrent();
				return value;
			}
		}
		@Override public void fillArray(double[] values, ContextProvider provider) {
			sampler.requireCurrent();
			if (values.length == 0) return;
			FunctionContext start = provider.forIndex(0);
			int x = start.blockX(), z = start.blockZ();
			boolean first = open(start);
			for (int i = 1; i < values.length; i++) {
				// A slice reuses one mutable context vertically. Capture coordinates, never its identity.
				FunctionContext next = provider.forIndex(i);
				if (next.blockX() == x && next.blockZ() == z) continue;
				x = next.blockX();
				z = next.blockZ();
				if (open(next) != first) {
					provider.fillAllDirectly(values, this);
					return;
				}
			}
			if (!first) Arrays.fill(values, 0.0);
			else try (TerrainWorldScope ignored = sampler.bind()) { argument.fillArray(values, provider); }
			sampler.requireCurrent();
		}
		@Override public DensityFunction mapAll(Visitor visitor) {
			try (TerrainWorldScope ignored = sampler.bind()) {
				var memo = visitor instanceof ChunkMapping mapper ? mapper.memo() : null;
				if (memo != null) {
					DensityFunction mapped = memo.get(this);
					if (mapped != null) return mapped;
				}
				DensityFunction result = visitor.apply(new BranchGate(argument.mapAll(visitor), inner, sampler));
				sampler.requireCurrent();
				if (memo != null) memo.put(this, result);
				return result;
			}
		}
		@Override public double minValue() { return Math.min(0.0, argument.minValue()); }
		@Override public double maxValue() { return Math.max(0.0, argument.maxValue()); }
		@Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return CODEC; }
	}
}
