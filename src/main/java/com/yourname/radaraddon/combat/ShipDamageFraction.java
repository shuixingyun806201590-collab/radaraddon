package com.yourname.radaraddon.combat;

/** Mass actually removed divided by the ship's recorded baseline. No Minecraft types. */
public final class ShipDamageFraction {
	private ShipDamageFraction() {
	}

	public static double posted(double removed, double baseline) {
		if (!Double.isFinite(removed) || !Double.isFinite(baseline) || removed <= 0.0 || baseline <= 0.0) return 0.0;
		double ratio = removed / baseline;
		if (ratio > 1.0) return 1.0;
		return ratio;
	}
}
