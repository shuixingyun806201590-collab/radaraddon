package com.yourname.radaraddon.worldgen.zone;

/**
 * TERR-1 (card 3.3) constants of {@code radaraddon:zone_field}. d is the signed distance to the zone border (outside positive).
 * <p>Vanilla 1.20.1 climate bands (Climate / OverworldBiomeBuilder):
 * continentalness: &lt; -1.05 mushroom fields; -1.05..-0.455 deep ocean; ..-0.19 ocean; ..-0.11 coast; ..0.03 near inland;
 * ..0.3 mid inland; &gt; 0.3 far inland. Erosion: 7 levels split at -0.78, -0.375, -0.2225, 0.05, 0.45, 0.55 (higher = flatter).
 */
public final class ZoneFieldConstants {
	private ZoneFieldConstants() {}

	/** Outside beyond this the input is returned untouched (= ZONE-1 SEA_HALF: the sea band is 2 x 256 wide). */
	public static final double OUTER = 256.0;
	/** Half width of the flat deep-sea strip down the middle of the band (128 blocks in all). */
	public static final double CORE = 64.0;

	/** Continentalness in the middle of the band: deep ocean (-1.05..-0.455); never below -1.05 (mushroom fields). */
	public static final double DEEP = -0.7;
	/** Continentalness inside the zone: LAND_MIN..LAND_MAX, all inland (0.12 mid inland .. 0.6 far inland). */
	public static final double LAND_MIN = 0.12, LAND_MAX = 0.6;
	/** Erosion inside the zone: ERO_MIN..ERO_MAX, erosion levels 3 (0.05..0.45) and 4 (0.45..0.55), the gentle ones. */
	public static final double ERO_MIN = 0.05, ERO_MAX = 0.55;
	/** Inside, erosion reaches its zone value at d = -ERO_FULL (ramp from -CORE). */
	public static final double ERO_FULL = 256.0;
	/** The vanilla range mapped onto 0..1 by {@link #remap} (continentalness and erosion noise both span about -1..1). */
	public static final double SRC_LO = -1.0, SRC_HI = 1.0;

	public static double smoothstep(double t) {
		if (t <= 0.0) return 0.0;
		if (t >= 1.0) return 1.0;
		return t * t * (3.0 - 2.0 * t);
	}

	/** s(v): vanilla value smoothly onto 0..1, keeping its ups and downs. */
	public static double remap(double v) {
		return smoothstep((v - SRC_LO) / (SRC_HI - SRC_LO));
	}

	/** Continentalness at distance d for vanilla value v (only called with d &lt; OUTER). */
	public static double continents(double v, double d) {
		if (d >= CORE) return DEEP + (v - DEEP) * smoothstep((d - CORE) / (OUTER - CORE));
		if (d >= -CORE) return DEEP;
		double land = LAND_MIN + (LAND_MAX - LAND_MIN) * remap(v);
		return DEEP + (land - DEEP) * smoothstep((-CORE - d) / (OUTER - CORE));
	}

	/** Erosion at distance d for vanilla value v (only called with d &lt; OUTER). */
	public static double erosion(double v, double d) {
		if (d >= -CORE) return v;
		double inner = ERO_MIN + (ERO_MAX - ERO_MIN) * remap(v);
		return v + (inner - v) * smoothstep((-CORE - d) / (ERO_FULL - CORE));
	}
}
