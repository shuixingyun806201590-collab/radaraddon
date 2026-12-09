package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.world.level.levelgen.DensityFunction;

/** Startup-only inspection: the selected generator must actually use TERR-2's river-cut final density. */
public final class ContinentRouterReview implements DensityFunction.Visitor {
	private boolean finalField;

	private ContinentRouterReview() {}

	public static boolean containsFinal(DensityFunction density) {
		if (density == null) return false;
		ContinentRouterReview review = new ContinentRouterReview();
		density.mapAll(review);
		return review.finalField;
	}

	@Override
	public DensityFunction apply(DensityFunction function) {
		if (function instanceof ContinentField field && field.role() == ContinentField.Role.FINAL) finalField = true;
		return function;
	}
}
