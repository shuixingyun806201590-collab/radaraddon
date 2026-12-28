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
	/** Outside, continentalness is back to the input exactly from d = RAMP_OUT on (ramp CORE..RAMP_OUT). 16 blocks short of OUTER:
	 *  terrain reads continentalness at noise-cell corners (4 blocks) and biomes at quart positions (up to 3 blocks away), and the
	 *  table may be off by up to 1-2 blocks; at 256 a column 1-4 blocks past the band still differed from vanilla (seed 42: 1 height,
	 *  1 biome). */
	public static final double RAMP_OUT = 240.0;
	/** Half width of the flat deep-sea strip down the middle of the band (128 blocks in all). */
	public static final double CORE = 64.0;

	/** Continentalness in the middle of the band: deep ocean (-1.05..-0.455); never below -1.05 (mushroom fields). */
	// Continentalness (biome input), not a block height. V9 limits the ocean floor in the regional FINAL only.
	public static final double DEEP = -0.7;
	/** Continentalness inside the zone: LAND_MIN..LAND_MAX, all far inland (&gt; 0.3). Card start values 0.12..0.6; raised after the
	 *  offline sweep (TERR-1 card 6): slightly drier (+1.5% columns above sea), no change in flatness. */
	public static final double LAND_MIN = 0.3, LAND_MAX = 0.9;
	/** Erosion inside the zone: ERO_MIN..ERO_MAX, inside erosion level 3 (0.05..0.45), the flat one below the swamp levels.
	 *  Card start values 0.05..0.55; sweep (constant erosion, one 512 tile): -0.3 dry 89% / flat 81%, 0.0 85% / 90%,
	 *  0.3 85% / 95%, 0.6 80% (swamp) / 97%, 0.8 52% / 98%. 0.45+ turns into swamp and floods. */
	public static final double ERO_MIN = 0.15, ERO_MAX = 0.40;
	/** Inside, erosion reaches its zone value at d = -ERO_FULL (ramp from -CORE). Card value 256; 128 makes the coast (where
	 *  continentalness crosses -0.19..-0.11) already gentle: inner-ramp steep columns 6.1% -&gt; 4.9%. */
	public static final double ERO_FULL = 128.0;
	/** Card v2: inside, the terrain offset (overworld/offset, which carries the -0.50375 base) is raised by LIFT (0.04 is about 5
	 *  blocks; cap 0.06), ramped in from d = -CORE to d = -OUTER, i.e. under water on the inner side of the band. Without it the flat
	 *  erosion levels sit at y65-67 and every small dip floods. */
	public static final double LIFT = 0.04;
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
		if (d >= RAMP_OUT) return v;
		if (d >= CORE) return DEEP + (v - DEEP) * smoothstep((d - CORE) / (RAMP_OUT - CORE));
		if (d >= -CORE) return DEEP;
		double land = LAND_MIN + (LAND_MAX - LAND_MIN) * remap(v);
		return DEEP + (land - DEEP) * smoothstep((-CORE - d) / (OUTER - CORE));
	}

	/** Offset at distance d for vanilla value v (only called with d &lt; OUTER). */
	public static double offset(double v, double d) {
		if (d >= -CORE) return v;
		return v + LIFT * smoothstep((-CORE - d) / (OUTER - CORE));
	}

	/** Erosion at distance d for vanilla value v (only called with d &lt; OUTER). */
	public static double erosion(double v, double d) {
		if (d >= -CORE) return v;
		double inner = ERO_MIN + (ERO_MAX - ERO_MIN) * remap(v);
		return v + (inner - v) * smoothstep((-CORE - d) / (ERO_FULL - CORE));
	}
}
