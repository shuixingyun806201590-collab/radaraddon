package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.ZoneFieldConstants;

/**
 * TERR-2 (card 3.2, 3.3): how the guide pushes the vanilla inputs, per point. Pure Java (offline tests call it directly).
 * <p>d is the signed distance to the zone border (TERR-1 table, outside positive). At d &gt;= -{@link ZoneFieldConstants#CORE}
 * every role returns exactly what TERR-1 returns (continentalness: the deep-sea band and vanilla beyond it; the rest: the input
 * untouched), so the area outside the band stays vanilla bit for bit. Inside, the guide value is faded in over the inner half of
 * the band: weight {@link #weight}(d) = 0 at d = -CORE, 1 at d = -OUTER. The guide coast is 2.9 km inside the border, so the
 * guide itself is deep sea where it fades in.
 */
public final class ContinentShaping {
	private ContinentShaping() {}
	private static final ThreadLocal<double[]> WATER_SCRATCH = ThreadLocal.withInitial(() -> new double[6]);
	/** V3 trunk water widths include interpolation margin beyond the requested 100 block minimum. */
	public static final double MAIN_WIDTH_MIN = 112, MAIN_WIDTH_MAX = 224;
	public static final double MAIN_DEPTH_MIN = 24, MAIN_DEPTH_MAX = 36;

	/** Card 3.2: share of the vanilla value kept on top of the guide target. */
	public static final double CONT_KEEP = 0.18, ERO_KEEP = 0.22;
	/** Windswept savanna guard (designer 11-24, checked against 1.20.1 OverworldBiomeBuilder.maybePickWindsweptSavannaBiome:
	 *  temperature band &gt; 1 (&gt;= -0.15), humidity band &lt; 4, weirdness slice max &gt;= 0, called for the erosion band 0.45..0.55):
	 *  there the temperature is pushed into band 1, so vanilla keeps its middle / windswept-hills choice. Margins: erosion
	 *  0.44..0.56, weirdness &gt;= -0.02, temperature &lt;= -0.17. */
	public static final double SAV_ERO_LO = 0.44, SAV_ERO_HI = 0.56, SAV_WEIRD = -0.02, SAV_TMAX = -0.17;
	/** Option G: erosion cap off the landmark range (guide erosion &gt;= RANGE_GUIDE_ERO); wetlands (guide erosion above WET_FROM)
	 *  follow the guide, with WET_KEEP of the vanilla value once at WET_FULL. */
	public static final double ERO_CAP = 0.44, RANGE_GUIDE_ERO = 0.2, WET_FROM = 0.40, WET_FULL = 0.60, WET_KEEP = 0.04;
	/** Card v2: erosion in the zone not below this, except where the guide itself is lower (the landmark range): erosion bands
	 *  0..1, below -0.375, carry peaks and snowy slopes. */
	public static final double ERO_FLOOR = -0.2;
	/** Card 3.2: weirdness kept away from 0 (|w| &gt;= RIDGE_MIN): no vanilla river valleys inside. */
	public static final double RIDGE_MIN = 0.2;
	/** Card 3.2: the 3D noise is multiplied by 1 - B3D_CUT on land (0.15 left), faded in over -200..200 blocks of coast distance. */
	public static final double B3D_CUT = 0.85, LAND_FADE_FROM = -500.0, LAND_FADE_TO = 0.0;   // v2: was -200..200; shore spires up to y175
	/** Card 3.2: cave entrances lifted to at least this (no mouth at the surface). */
	public static final double ENTRANCE_SHUT = 1.5;
	/** Climate: share of the vanilla value kept, and the temperate clamp for dry ground (card 2: -0.12..0.18). */
	public static final double TEMP_KEEP = 0.5, VEG_KEEP = 0.45, DRY = -0.3, DRY_TMIN = -0.12, DRY_TMAX = 0.18;
	/** Card 3.1 (user 11-24 "the whole island temperate"): zone-wide temperature cap; vanilla's hot band (savanna, desert,
	 *  badlands, jungle) starts at 0.2. Faded into the sea band with the guide weight like every other role. */
	public static final double TEMP_MAX = 0.18;
	/** Card 3.3: river bank in the offset: pulled to the water level + 1 within this reach of the channel edge (1.2 w + 20). */
	public static final double BANK_W = 1.2, BANK_ADD = 20.0;
	/** Card 3.2 (designer 11-24, option A): inland tilt in blocks, 0 at the guide coast rising smoothly to TILT at TILT_TO blocks
	 *  inland (3-6 km allowed, at most +10); none in the sea band (the guide weight is 0 there). */
	public static final double TILT = Double.parseDouble(System.getProperty("terr2.tilt", "10")), TILT_TO = Double.parseDouble(System.getProperty("terr2.tiltTo", "3000"));
	/** Offset units: 128 blocks per 1.0, base height y128 (vanilla overworld depth = offset - y / 128). */
	public static final double OFFSET_SCALE = 128.0;

	public static double smoothstep(double e0, double e1, double x) {
		double t = (x - e0) / (e1 - e0);
		t = t < 0 ? 0 : t > 1 ? 1 : t;
		return t * t * (3 - 2 * t);
	}

	private static double lerp(double a, double b, double t) {
		return a + (b - a) * Math.max(0, Math.min(1, t));
	}

	/** Weight of the guide at border distance d (0 at -CORE and outward, 1 from -OUTER inward). */
	public static double weight(double d) {
		if (d >= -ZoneFieldConstants.CORE) return 0;
		return ZoneFieldConstants.smoothstep((-ZoneFieldConstants.CORE - d) / (ZoneFieldConstants.OUTER - ZoneFieldConstants.CORE));
	}

	// Keep the base offset, drainage inputs and climate identical to V8. Noise and the vanilla bottom
	// slide can both defeat a negative offset, so apply these solid-top bounds after interpolation.
	public static final int OCEAN_FLOOR = -59; // highest vanilla bedrock is -60
	public static final int SHELF_END = 384, ABYSS_START = 832, OUTER_RELEASE = 32;

	public record Bed(int low, int high) {
		public int limit(int top) { return Math.max(low, Math.min(high, top)); }
		public double density(double v, int y) {
			if (y > high) return Math.min(v, -.125);
			if (y <= low) return Math.max(v, .125);
			return v;
		}
	}
	private static final Bed ABYSS = new Bed(OCEAN_FLOOR, OCEAN_FLOOR);

	/** Negative dc is offshore. The second distance is relative to the OUTER edge of the 2 km sea.
	 * Release to the unmodified ocean before the 64..240 native island blend. Both inputs are in blocks.
	 * Null leaves the entire column (including caves) to the original recipe. */
	public static Bed oceanBed(ContinentGuide guide, double seaDistance, int x, int z) {
		if (guide == null || guide.version < ContinentGuide.DEEP_OCEAN || seaDistance >= OUTER_RELEASE) return null;
		if (guide.v9()) {
			Bed coast = CoastArchetype.bed(guide,x,z);
			if (coast != null) return coast;
		}
		double run = Math.min(-guide.coast(x, z), SHELF_END + OUTER_RELEASE - seaDistance);
		if (run <= SHELF_END || (guide.nearWater(x, z) && guide.water(x, z, WATER_SCRATCH.get()))) return null;
		return bedProfile(run);
	}

	/** Same shoulder envelope for the centre chunk and the distant height field. */
	public static double trunkTop(ContinentGuide g,int x,int z,double naturalTop) {
		return g == null || !g.v9() ? naturalTop : g.trunks().bank(x,z,naturalTop);
	}

	static Bed bedProfile(double run) {
		if (run >= ABYSS_START) return ABYSS;
		// First retain the native shelf between two converging bounds, then cut a continuous
		// slope with a solid foundation. This never needs a second NoiseChunk or a vertical scan.
		double cap = lerp(76, OCEAN_FLOOR, smoothstep(SHELF_END, ABYSS_START, run));
		double base = lerp(-64, cap, smoothstep(448, 576, run));
		return new Bed((int) Math.round(base), (int) Math.round(cap));
	}

	/** Card 3.2: continentalness target by distance to the guide coast (deep sea -0.75 .. coast -0.08 .. inland 0.5). */
	public static double continentsTarget(double dc) {
		if (dc <= -1200) return -0.75;
		if (dc <= -150) return lerp(-0.75, -0.2, (dc + 1200) / 1050);
		if (dc <= 0) return lerp(-0.2, -0.08, (dc + 150) / 150);
		if (dc <= 500) return lerp(-0.08, 0.12, dc / 500);
		if (dc <= 3000) return lerp(0.12, 0.35, (dc - 500) / 2500);
		return Math.min(0.5, 0.35 + 0.15 * (dc - 3000) / 5000);
	}

	public static double continents(double v, double d, double x, double z, ContinentGuide g) {
		if (d >= -ZoneFieldConstants.CORE || g == null) return ZoneFieldConstants.continents(v, d);
		double target = continentsTarget(g.coast(x, z)) + CONT_KEEP * v;
		return ZoneFieldConstants.DEEP + (target - ZoneFieldConstants.DEEP) * weight(d);
	}

	public static double erosion(double v, double d, double x, double z, ContinentGuide g) {
		if (g == null) return ZoneFieldConstants.erosion(v, d);
		double w = weight(d);
		if (w <= 0) return v;
		double ge = g.erosion(x, z);
		double t = Math.max(Math.min(ERO_FLOOR, ge), Math.min(1, ge + ERO_KEEP * v));   // v2: no slopes or peaks except the landmark range
		// option G (designer 11-24): vanilla gives windswept biomes in the erosion band 0.45..0.55 whatever the temperature or the
		// weirdness sign, so off the landmark range erosion stays below it (cap), except in the guide's wetlands (target ~0.62,
		// erosion follows the guide with little noise, so the band is only the wetland's thin edge)
		if (ge >= RANGE_GUIDE_ERO) {
			double capped = Math.min(t, ERO_CAP);
			double wet = ge + WET_KEEP * v * smoothstep(ERO_CAP, WET_FULL, ge);
			t = capped + (wet - capped) * smoothstep(WET_FROM, ERO_CAP + 0.02, ge);
		}
		return v + (t - v) * w;
	}

	public static double ridges(double v, double d, double x, double z, ContinentGuide g) {
		double w = g == null ? 0 : weight(d);
		if (w <= 0) return v;
		double k = smoothstep(-400, -200, g.coast(x, z));               // vanilla at sea, |w| >= 0.2 on land
		double t = Math.signum(v) * (RIDGE_MIN + (1 - RIDGE_MIN) * Math.abs(v));
		return v + (t - v) * k * w;
	}

	/** Offset: plateau lift, and river banks pulled to the water level + 1 (card 3.3); {@code r} is a scratch array of 3. */
	public static double offset(double v, double d, double x, double z, ContinentGuide g, double[] r) {
		if (g == null) return ZoneFieldConstants.offset(v, d);
		double w = weight(d);
		if (w <= 0) return v;
		double coast = g.coast(x, z), lift = g.lift(x, z);
		double base = v;
		if (g.version >= ContinentGuide.TERRACES && coast > 128 && lift < 12) {
			// Reduce only small deviations around the lowland datum. Keep
			// valleys, wetlands, the watershed and the landmark range.
			double erosion = g.erosion(x, z);
			double plain = smoothstep(128, 640, coast) * (1 - smoothstep(3, 12, lift))
					* smoothstep(0.18, 0.32, erosion) * (1 - smoothstep(.40, .54, erosion));
			double deviation = 128 + v * OFFSET_SCALE - 67;
			double flatten = g.version >= ContinentGuide.WILDLANDS ? .45 : g.version >= ContinentGuide.FORESTS ? .64 : .50;
			base -= plain * flatten * deviation * (1 - smoothstep(6, 18, Math.abs(deviation))) / OFFSET_SCALE;
		}
		double t = base + (lift + TILT * smoothstep(0, TILT_TO, coast)) / OFFSET_SCALE;
		if (g.version >= 3) {
			double[] water = r.length >= 6 ? r : WATER_SCRATCH.get();
			if (g.water(x, z, water)) {
				double edge = water[0];
				if (edge < 0) t = (water[1] - 128) / OFFSET_SCALE;
				else {
					double blend = smoothstep(0, water[3], edge);
					double rim = water[4] < 0 ? water[4] : water[4] * StrictMath.sin(Math.PI * Math.min(1, edge / water[3]));
					double bank = (water[2] + 1 + rim - 128) / OFFSET_SCALE;
					t = bank + (t - bank) * blend;
				}
			}
			return v + (t - v) * w;
		}
		if (g.river(x, z, r)) {
			double rd = r[0], rw = r[1], wl = Math.max(63, r[2]);
			double half = rw / 2, bank = BANK_W * rw + BANK_ADD;
			if (rd < half) t = (bedY(wl, rw) - 128) / OFFSET_SCALE;     // channel floor
			else if (rd < half + bank) {
				double s = smoothstep(half, half + bank, rd);
				t = ((wl + 1 - 128) / OFFSET_SCALE) * (1 - s) + t * s;  // banks: a block above the water, easing back to the land
			}
		}
		return v + (t - v) * w;
	}

	public static double base3d(double v, double d, double x, double z, ContinentGuide g) {
		double w = g == null ? 0 : weight(d);
		if (w <= 0) return v;
		// V3 has one monotone surface per column. Offset/factor/jaggedness still retain the mountain silhouette.
		if (g.version >= 3) return v * (1 - w);
		double k = smoothstep(LAND_FADE_FROM, LAND_FADE_TO, g.coast(x, z)) * w;
		return v * (1 - B3D_CUT * k);
	}

	public static double entrances(double v, double d, double x, double z, ContinentGuide g) {
		double w = g == null ? 0 : weight(d);
		if (w <= 0) return v;
		double k = smoothstep(LAND_FADE_FROM, LAND_FADE_TO, g.coast(x, z)) * w;
		return v + k * Math.max(0, ENTRANCE_SHUT - v);
	}

	public static double temperature(double v, double d, double x, double z, ContinentGuide g) {
		return temperature(v, d, x, z, g, Double.NaN, Double.NaN);
	}

	/** {@code erosion}/{@code weirdness}: the router's values at the point (NaN when not wired: no savanna guard). */
	public static double temperature(double v, double d, double x, double z, ContinentGuide g, double erosion, double weirdness) {
		double w = g == null ? 0 : weight(d);
		if (w <= 0) return v;
		double t = TEMP_KEEP * v + g.tempBias(x, z);
		t = Math.min(TEMP_MAX, t);                                                    // temperate everywhere: no hot biomes
		if (erosion >= SAV_ERO_LO && erosion <= SAV_ERO_HI && weirdness >= SAV_WEIRD) t = Math.min(SAV_TMAX, t);   // no windswept savanna
		if (g.vegBias(x, z) < DRY) t = Math.max(DRY_TMIN, Math.min(DRY_TMAX, t));   // dry ground: no snow fields on the plateau either
		return v + (t - v) * w;
	}

	public static double vegetation(double v, double d, double x, double z, ContinentGuide g) {
		double w = g == null ? 0 : weight(d);
		if (w <= 0) return v;
		double t = VEG_KEEP * v + g.vegBias(x, z);
		return v + (t - v) * w;
	}

	/** Card v2: the top slide (vanilla y_clamped_gradient 240..256, 1 -&gt; 0), moved up by the guide's slide on the range. */
	public static double topSlide(double v, double d, int y, double x, double z, ContinentGuide g) {
		if (g == null || weight(d) <= 0) return v;
		double sh = g.slide(x, z) * weight(d);
		if (sh <= 0) return v;
		double t = 1.0 - (y - (240.0 + sh)) / 16.0;
		return t < 0 ? 0 : t > 1 ? 1 : t;
	}

	/** V3 width grows continuously from a mountain stream into a trunk at catchment 10 km². */
	public static double waterWidth(double catchment) {
		if (catchment >= ContinentGuideBuilder.A_MIN)
			return Math.min(MAIN_WIDTH_MAX, MAIN_WIDTH_MIN + 6 * (Math.sqrt(catchment) - Math.sqrt(ContinentGuideBuilder.A_MIN)));
		return 14 + (MAIN_WIDTH_MIN - 14) * smoothstep(0.15, ContinentGuideBuilder.A_MIN, catchment);
	}

	public static double waterBank(double width) { return Math.max(64, Math.min(128, width * 0.60)); }

	// Bounded continuous patches in world coordinates. Used on both sides of chunk boundaries.
	static double shelf(long seed, double x, double z) {
		double u = x + (seed & 1023), v = z + ((seed >>> 10) & 1023);
		return .5 + .31 * StrictMath.sin(u * .091 + v * .047)
				+ .19 * StrictMath.sin(v * .19 - u * .11);
	}

	/** Broad deep main slot, then a continuous rise to a one-block shoreline shelf. */
	public static double waterBed(double level, double width, double distance) {
		double depth = width >= MAIN_WIDTH_MIN ? Math.min(MAIN_DEPTH_MAX, MAIN_DEPTH_MIN + (width - MAIN_WIDTH_MIN) * 0.11)
				: 6 + 18 * smoothstep(14, MAIN_WIDTH_MIN, width);
		double radial = Math.max(0, distance / (width / 2));
		double actualDepth = depth - (depth - 1) * smoothstep(0.55, 1, radial);
		return Math.floor(level - Math.max(1, actualDepth));
	}

	/** Guaranteed solid support below the near bank; the offset supplies the smoothly blended natural hillside above it. */
	public static double waterBankTop(double[] water) {
		return water[2] + 1 + Math.min(0, water[4]) - Math.max(0, water[0]) * 0.5;
	}

	/** V3 complete river/lake density. The same column data is used by feature water placement and terrain prediction. */
	public static double finalWaterDensity(double v, int y, double[] water) {
		if (water[0] < 0) return y <= water[1] ? Math.max(v, 0.5) : -1.0;
		if (water[0] >= water[3]) return v;
		// No dry annulus around a submerged end cap, even with positive interpolated terrain noise.
		if (water[4] < -3 && water[0] < -water[4] * 2 && y > waterBankTop(water)) return -1;
		return y <= waterBankTop(water) ? Math.max(v, 0.5) : v;
	}

	/** Card 3.3: river bed = water level - (1 + round(width / 12)). */
	public static double bedY(double wl, double width) {
		return wl - (1 + Math.round(width / 12.0));
	}

	/**
	 * Final density with the river cut (card 3.3), for a column whose nearest river point gave {@code rd, rw, wl}: inside the
	 * channel air above the bed and rock below; on the banks rock up to wl + 1 - (distance from the edge) / 2 (not for rivers at
	 * sea level). Otherwise v.
	 */
	public static double finalDensity(double v, int y, double rd, double rw, double wl) {
		wl = Math.max(63, wl);
		double half = rw / 2;
		if (rd >= half) {
			if (wl <= 63 || rd >= half + ContinentGuide.BANK_REACH) return v;
			double top = wl + 1 - (rd - half) * 0.5;
			return y <= top ? Math.max(v, 0.5) : v;
		}
		return y <= bedY(wl, rw) ? Math.max(v, 0.5) : -1.0;
	}
}
