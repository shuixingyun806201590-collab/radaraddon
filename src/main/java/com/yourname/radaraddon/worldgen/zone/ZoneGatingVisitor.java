package com.yourname.radaraddon.worldgen.zone;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/**
 * TERR-0: the visitor {@link ZoneBlendFunction#mapAll} hands down one side. It forwards everything to the real visitor —
 * including {@link #visitNoise}, which is how RandomState binds noises (a plain lambda would leave every noise unbound and
 * the terrain all zeros) — and puts a {@link ZoneGateFunction} right under each cache/interpolation marker first.
 */
public final class ZoneGatingVisitor implements DensityFunction.Visitor {
	private final DensityFunction.Visitor visitor;
	private final int side;
	private final double edge;

	public ZoneGatingVisitor(DensityFunction.Visitor visitor, int side, double edge) {
		this.visitor = visitor;
		this.side = side;
		this.edge = edge;
	}

	@Override
	public DensityFunction apply(DensityFunction f) {
		if (f instanceof DensityFunctions.MarkerOrMarked m && !(m.wrapped() instanceof ZoneGateFunction)) {
			DensityFunction rebuilt = remark(m, new ZoneGateFunction(m.wrapped(), side, edge));
			if (rebuilt != null) f = rebuilt;
		}
		return visitor.apply(f);
	}

	@Override
	public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder noise) {
		return visitor.visitNoise(noise);
	}

	/** Same marker type around a new argument; null for a type this code does not know (left ungated). */
	private static DensityFunction remark(DensityFunctions.MarkerOrMarked m, DensityFunction arg) {
		Object type = m.type();   // the enum is package-private: go by its serialized name
		String name = type instanceof StringRepresentable sr ? sr.getSerializedName() : "";
		return switch (name) {
			case "interpolated" -> DensityFunctions.interpolated(arg);
			case "flat_cache" -> DensityFunctions.flatCache(arg);
			case "cache_2d" -> DensityFunctions.cache2d(arg);
			case "cache_once" -> DensityFunctions.cacheOnce(arg);
			case "cache_all_in_cell" -> DensityFunctions.cacheAllInCell(arg);
			default -> null;
		};
	}
}
