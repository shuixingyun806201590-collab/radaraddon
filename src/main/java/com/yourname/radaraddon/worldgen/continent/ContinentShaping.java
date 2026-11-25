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

	/** Card 3.2: share of the vanilla value kept on top of the guide target. */
	public static final double CONT_KEEP = 0.18, ERO_KEEP = 0.22;
	/** Windswept savanna guard (designer 11-24, checked against 1.20.1 OverworldBiomeBuilder.maybePickWindsweptSavannaBiome:
	 *  temperature band &gt; 1 (&gt;= -0.15), humidity band &lt; 4, weirdness slice max &gt;= 0, called for the erosion band 0.45..0.55):
	 *  there the temperature is pushed into band 1, so vanilla keeps its middle / windswept-hills choice. Margins: erosion
	 *  0.44..0.56, weirdness &gt;= -0.02, temperature &lt;= -0.17. */
	/** Option G: terrain erosion cap off the landmark range (guide erosion &gt;= RANGE_GUIDE_ERO), wetlands included (round 3). */
	public static final double BAND_LO = 0.44, BAND_HI = 0.56, WET_CUT = 0.5;
	public static final double ERO_CAP = 0.44, RANGE_GUIDE_ERO = 0.2;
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
		// round 3 (designer 11-25): off the landmark range the terrain erosion stays below vanilla's windswept band everywhere, the
		// wetlands included (a terrain erosion crossing 0.45..0.55 raised a rim round each wetland); the swamp comes from the
		// biome-only erosion below
		if (ge >= RANGE_GUIDE_ERO) t = Math.min(t, ERO_CAP);
		return v + (t - v) * w;
	}

	/**
	 * Biome-only erosion (router erosion slot, designer 11-25): {@code v} is the terrain erosion. Off the landmark range the
	 * guide's wetlands (guide erosion &gt;= WET_CUT, a smooth warped field) read the swamp band, everything else stays below
	 * vanilla's windswept band 0.45..0.55, so no windswept (gravel / stone) ring is left. Heights never read this slot; the aquifer only compares it with -0.225, untouched here.
	 */
	public static double biomeErosion(double v, double d, double x, double z, ContinentGuide g) {
		if (g == null) return v;
		double w = weight(d);
		if (w <= 0) return v;
		double ge = g.erosion(x, z);
		if (ge < RANGE_GUIDE_ERO) return v;                                         // the landmark range: as the terrain
		double cut = ge + 0.09 * vnoise(x / 170, z / 170, 23) + 0.05 * vnoise(x / 70, z / 70, 29);   // ragged edge, not the grid's contour
		double t = cut >= WET_CUT ? Math.max(BAND_HI, ge) : Math.min(v, BAND_LO);    // wetland: swamp band; elsewhere below windswept
		double e = v + (t - v) * w;
		return e > BAND_LO && e < BAND_HI ? (e < 0.5 ? BAND_LO : BAND_HI) : e;
	}

	/**
	 * Designer 11-25: where the weirdness is read, as a block offset {x, z}. Vanilla's valleys follow the closed loops of the
	 * weirdness noise, which drew near-perfect rings (most on the high range); a two-scale warp bends them into irregular
	 * valleys. Fades out with the zone weight, so outside the zone nothing changes.
	 */
	public static boolean rangeWarp(double x, double z, double d, ContinentGuide g, double[] out) {
		if (g == null) return false;
		double a = weight(d) * (0.6 + 0.4 * smoothstep(0, 20, g.slide(x, z)));   // the whole zone (rings on the plains too), most on the range
		if (a <= 0) return false;
		out[0] = a * (RW_AMP * vnoise(x / RW_SCALE, z / RW_SCALE, 11) + RW_AMP2 * vnoise(x / RW_SCALE2, z / RW_SCALE2, 13));
		out[1] = a * (RW_AMP * vnoise(x / RW_SCALE, z / RW_SCALE, 17) + RW_AMP2 * vnoise(x / RW_SCALE2, z / RW_SCALE2, 19));
		return true;
	}

	/** Warp amplitudes / scales (blocks): the summed slope stays below 1 (quintic fade peaks at 1.875 / scale), so it never folds. */
	public static final double RW_AMP = 130, RW_SCALE = 500, RW_AMP2 = 50, RW_SCALE2 = 200;

	/** Smooth value noise in [-1, 1] on a unit lattice (deterministic hash, quintic fade). */
	static double vnoise(double x, double z, int salt) {
		double fx = Math.floor(x), fz = Math.floor(z);
		long ix = (long) fx, iz = (long) fz;
		double u = fade(x - fx), w = fade(z - fz);
		double a = lat(ix, iz, salt), b = lat(ix + 1, iz, salt), c = lat(ix, iz + 1, salt), e = lat(ix + 1, iz + 1, salt);
		return (a + (b - a) * u) * (1 - w) + (c + (e - c) * u) * w;
	}

	private static double fade(double t) { return t * t * t * (t * (t * 6 - 15) + 10); }

	private static double lat(long x, long z, int salt) {
		long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
		h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
		h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
		h ^= h >>> 31;
		return (h >>> 11) * 0x1.0p-53 * 2 - 1;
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
		double t = v + (g.lift(x, z) + TILT * smoothstep(0, TILT_TO, g.coast(x, z))) / OFFSET_SCALE;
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
		double k = smoothstep(LAND_FADE_FROM, LAND_FADE_TO, g.coast(x, z)) * w;
		return v * (1 - B3D_CUT * k);
	}

	public static double entrances(double v, double d, double x, double z, ContinentGuide g) {
		double w = g == null ? 0 : weight(d);
		if (w <= 0) return v;
		double k = smoothstep(LAND_FADE_FROM, LAND_FADE_TO, g.coast(x, z)) * w;
		return v + k * Math.max(0, ENTRANCE_SHUT - v);
	}

	/** Round 3: the windswept-savanna guard is gone (biome erosion never reaches the windswept band off the range). */
	public static double temperature(double v, double d, double x, double z, ContinentGuide g) {
		double w = g == null ? 0 : weight(d);
		if (w <= 0) return v;
		double t = TEMP_KEEP * v + g.tempBias(x, z);
		t = Math.min(TEMP_MAX, t);                                                    // temperate everywhere: no hot biomes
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
