package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.worldgen.continent.GuideMath.Grid;
import com.yourname.radaraddon.worldgen.continent.GuideMath.Rng;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static com.yourname.radaraddon.worldgen.continent.GuideMath.clamp;
import static com.yourname.radaraddon.worldgen.continent.GuideMath.smoothstep;

/**
 * TERR-2 (card 3.1): builds the continent guide map from the world seed and the zone polygon ({@code CampaignZoneSpec}); a port
 * of {@code tools/ai/terr2/guide.py}. Pure Java, deterministic for a seed (own random numbers). Two stages, because a river's
 * water level is measured on the real terrain:
 * <ol><li>{@link #build}: coast, fjords, islands, mountains, passes, wind and climate, plateau, flow directions and the river
 * cells; {@link Stage1#guideWithoutRivers()} is the guide the generator samples the ground with (no channels cut);</li>
 * <li>{@link Stage1#finish}: given the ground height at each river cell centre, sets the water levels (the 30th percentile of
 * the ground within 400 blocks, minus 2, never rising downstream, floored, at least 63) and lays out the river courses.</li></ol>
 */
public final class ContinentGuideBuilder {
	/** Coarse cell of the big picture (blocks); the guide is stored on this grid and read bilinearly. */
	public static final double C = 32.0;
	/** Margin around the polygon's bounding box (blocks). */
	public static final double MARGIN = 1500.0;
	/** Card 3.1: a cell is a river from this catchment (km2) and below this guide elevation. */
	public static final double A_MIN = 10.0, GEL_MAX = 140.0;
	/** Card 3.1: width = W0 + W1 * sqrt(catchment km2) blocks. */
	public static final double W0 = 6.0, W1 = 3.2;
	/** Card 3.1: meander amplitude cap (blocks), only on flat guide ground. */
	public static final double MEANDER = 70.0;
	/** The std of {@link Grid#fbm}(1500, 2): the meander field is divided by it (so about MEANDER at one std, capped at MEANDER). */
	static final double MEANDER_FIELD_STD = 0.66;
	/** River point spacing after the bends (blocks). */
	public static final double STEP = 4.0;
	/** Card v2 (user 11-24 "East European plain"): no fjords, no coastal range; the main range is a low watershed ridge raised
	 *  by HILL_LIFT blocks (erosion target not below HILL_ERO), the mid massifs gentle swells of MASSIF_LIFT; the plateau is a
	 *  tableland of TABLE_LIFT blocks with an edge about TABLE_SIGMA cells of blur wide; humidity wet in the north, dry in the south. */
	public static final boolean FJORDS = false;
	/** Card v2 4b wetlands: share of land, erosion target, rules (blocks from the coast, from a river, guide-elevation
	 *  percentile), and the edge half-width in noise units (the guide grid and its bilinear read make the edge about one cell). */
	public static final boolean WETLANDS = !"false".equals(System.getProperty("terr2.wetlands"));
	public static final double WET_SHARE = 0.02, WET_ERO = 0.62, WET_COAST = 1000, WET_RIVER = 1500, WET_GEL_PCT = 45, WET_EDGE = 0.01, WET_GUIDE_MAX = 0.40;
	/** Card v2 landmark range (user 11-24 "some snowy mountains as landmarks"): at one end of the island, away from the peninsula
	 *  and the bay; length RANGE_LEN, half width RANGE_HALF (blocks), v1 core erosion, read "further inland" like v1's ranges. */
	/** Card v2 (user 11-24): the landmark range tops out about y300 (world top 320 unchanged): its core is lifted RANGE_LIFT blocks. */
	public static final double RANGE_LIFT = 80;
	/** ... and the overworld top slide (vanilla: air from y256) is moved up by RANGE_SLIDE blocks over the range core. */
	public static final double RANGE_SLIDE = 40;
	public static final double RANGE_LEN_MIN = 12500, RANGE_LEN_MAX = 14000, RANGE_W_MIN = 3000, RANGE_W_MAX = 4000, RANGE_AT = 0.45;
	public static final double HILL_LIFT = 22, HILL_ERO = 0.38 - 0.30, MASSIF_LIFT = 10, TABLE_LIFT = 18, TABLE_SIGMA = 10;
	/** Passes of a 1-2-1 average over the bent course (not in guide.py; offline seed 12345 had 7 turns over 90 degrees, card limit 5). */
	public static final int SMOOTH_PASSES = 4;
	/** Water level rules (card 2): percentile, radius, drop. */
	public static final double LEVEL_PCT = 30, LEVEL_RADIUS = 400, LEVEL_DROP = 2, SEA = 63;

	private static final int[][] DIRS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-1, -1}, {-1, 1}, {1, -1}, {1, 1}};

	private ContinentGuideBuilder() {}

	/** Stage 1 result: everything except water levels and river courses. */
	public static final class Stage1 {
		final long seed;
		final int version;
		final List<ContinentLakePlan> lakePlans;
		final double[] xs, zs;
		final Grid g;
		final Rng rng;
		final float[] dcOut, ero, vb, tb, lift, slide;
		final double[] gel, acc;
		final boolean[] land, riv;
		final int[] down, order;
		final int orderLen;
		final int[] rc;
		final ContinentGuide noRivers;
		/** Landmarks for test views: {kind (0 fjord, 1 pass), x, z}. Not part of the guide. */
		final List<double[]> landmarks = new ArrayList<>();

		Stage1(int version, List<ContinentLakePlan> lakePlans, long seed, double[] xs, double[] zs, Grid g, Rng rng, float[] dcOut, float[] ero, float[] vb, float[] tb, float[] lift, float[] slide,
				double[] gel, double[] acc, boolean[] land, boolean[] riv, int[] down, int[] order, int orderLen, int[] rc) {
			this.version = version; this.lakePlans = List.copyOf(lakePlans);
			this.slide = slide;
			this.seed = seed; this.xs = xs; this.zs = zs; this.g = g; this.rng = rng; this.dcOut = dcOut; this.ero = ero; this.vb = vb;
			this.tb = tb; this.lift = lift; this.gel = gel; this.acc = acc; this.land = land; this.riv = riv; this.down = down;
			this.order = order; this.orderLen = orderLen; this.rc = rc;
			this.noRivers = new ContinentGuide(version, seed, xs, zs, g.x0, g.z0, g.nx, g.nz, (float) g.c, dcOut, ero, vb, tb, lift, slide,
					new float[0], new float[0], new float[0], new float[0], new int[0], new ContinentLake[0]);
		}

		/** Landmarks for tests and views: {kind, x, z, ...}: 0 fjord (v1), 1 ridge point (v1 pass), 2 landmark range centre,
		 *  3 landmark range crest point {3, x, z, half width}. */
		public List<double[]> landmarks() { return landmarks; }

		/** The guide without rivers: the generator samples the ground along the rivers with it. */
		public ContinentGuide guideWithoutRivers() { return noRivers; }

		/** Native ground samples: river centres first, then each v3 lake centre and its complete sixteen-point rim. */
		public int riverCells() { return rc.length + lakePlans.size() * ContinentHydrologyBuilder.SAMPLES_PER_LAKE; }
		public int riverCellX(int k) {
			if (k < rc.length) return (int) Math.floor(g.cx(rc[k]));
			int q = k - rc.length;
			return ContinentHydrologyBuilder.sampleX(lakePlans.get(q / ContinentHydrologyBuilder.SAMPLES_PER_LAKE), q % ContinentHydrologyBuilder.SAMPLES_PER_LAKE);
		}
		public int riverCellZ(int k) {
			if (k < rc.length) return (int) Math.floor(g.cz(rc[k]));
			int q = k - rc.length;
			return ContinentHydrologyBuilder.sampleZ(lakePlans.get(q / ContinentHydrologyBuilder.SAMPLES_PER_LAKE), q % ContinentHydrologyBuilder.SAMPLES_PER_LAKE);
		}

		/** Stage 2: all native ground samples with the no-water guide installed. */
		public ContinentGuide finish(int[] ground) {
			if (ground.length != riverCells()) throw new IllegalArgumentException("ground samples " + ground.length + " != requested " + riverCells());
			return ContinentGuideBuilder.finish(this, ground);
		}
	}

	/** Ground height of the generator (top solid block) with the guide currently installed. */
	public interface Ground {
		int top(int x, int z);
	}

	/**
	 * Both stages (shared with the offline bench): stage 1, the guide without rivers installed while the ground is sampled at the
	 * river cells (a few parallel workers), stage 2. Leaves the guide without rivers installed; the caller installs the result.
	 */
	public static ContinentGuide buildAll(long seed, double[] xs, double[] zs, Ground ground) {
		return buildAll(seed, xs, zs, ground, ContinentGuide.VERSION);
	}

	static ContinentGuide buildAll(long seed, double[] xs, double[] zs, Ground ground, int version) {
		Stage1 s1 = build(seed, xs, zs, version);
		ContinentTerrain.set(s1.guideWithoutRivers());
		int n = s1.riverCells();
		int[] top = new int[n];
		java.util.concurrent.ForkJoinPool pool = new java.util.concurrent.ForkJoinPool(Math.max(1, Math.min(12, Runtime.getRuntime().availableProcessors())));
		try {
			return pool.submit(() -> {
				IntStream.range(0, n).parallel().forEach(k -> top[k] = ground.top(s1.riverCellX(k), s1.riverCellZ(k)));
				return finish(s1, top, ground);
			}).get();
		} catch (Exception e) {
			throw new IllegalStateException("continent survey failed", e);
		} finally {
			pool.shutdown();
		}
	}

	/** The first non-land drainage cell can be behind a beach after the meander. Seek open sea
	 * after bending, preferring a continuation that stays in water over cutting through a headland. */
	static void extendMouth(ContinentGuide g, List<double[]> points) {
		double[] end = points.get(points.size() - 1), prev = points.get(Math.max(0, points.size() - 15));
		double heading = StrictMath.atan2(end[1] - prev[1], end[0] - prev[0]);
		double best = Double.POSITIVE_INFINITY, dx = 0, dz = 0;
		int length = 0;
		for (int i = 0; i < 48; i++) {
			double a = i * Math.PI / 24, ux = StrictMath.cos(a), uz = StrictMath.sin(a);
			double cost = 88 * (1 - StrictMath.cos(a - heading));
			for (int d = 16; d <= 2048; d += 16) {
				double coast = g.coast(end[0] + d * ux, end[1] + d * uz);
				cost += 16 + Math.max(0, coast) * .7;
				if (cost >= best) break;
				if (coast <= -352) {
					best = cost; dx = ux; dz = uz; length = d; break;
				}
			}
		}
		for (int d = 2; d <= length; d += 2) {
			double t = (double) d / length;
			double bend = StrictMath.sin(t * Math.PI) * Math.min(32, length * .1)
					* StrictMath.sin(heading - StrictMath.atan2(dz, dx));
			double width = Math.min(232, end[2] * (1 + .32 * ContinentShaping.smoothstep(0, .73, t)));
			points.add(new double[]{end[0] + d * dx - bend * dz, end[1] + d * dz + bend * dx, width, SEA});
		}
	}

	/** Stage 1 (see the class comment). {@code xs}/{@code zs}: the zone polygon (CampaignZoneSpec). */
	public static Stage1 build(long seed, double[] xs, double[] zs) { return build(seed, xs, zs, ContinentGuide.VERSION); }

	/** Retained for exact legacy fixtures and migration checks; saved v2 worlds are read rather than rebuilt. */
	public static Stage1 buildLegacy(long seed, double[] xs, double[] zs) { return build(seed, xs, zs, ContinentGuide.LEGACY_VERSION); }

	private static Stage1 build(long seed, double[] xs, double[] zs, int version) {
		double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
		for (int i = 0; i < xs.length; i++) {
			minX = Math.min(minX, xs[i]); maxX = Math.max(maxX, xs[i]); minZ = Math.min(minZ, zs[i]); maxZ = Math.max(maxZ, zs[i]);
		}
		double x0 = Math.floor(minX - MARGIN), z0 = Math.floor(minZ - MARGIN);
		int nx = (int) ((maxX + MARGIN - x0) / C), nz = (int) ((maxZ + MARGIN - z0) / C);
		Grid g = new Grid(x0, z0, nx, nz, C);
		int n = g.n;
		Rng rng = new Rng(seed * 0x5DEECE66DL + 0x7E2F_C0A5L);

		double[] sd = new double[n];
		IntStream.range(0, n).parallel().forEach(i -> sd[i] = CampaignSingleZone.signedDistance(xs, zs, g.cx(i), g.cz(i)));

		// ---------------- coast (the game's continentalness noise roughens it further)
		double[] L = new double[n];
		{
			double[] w = g.warp(rng, g.fbm(rng, 7000, 5, 0.55), 1800, 5000);
			for (int i = 0; i < n; i++) L[i] = (-sd[i] - 2900) / 2600.0 + 0.5 * w[i];
		}
		double c0x = 0, c0z = 0;
		int cnt = 0;
		for (int i = 0; i < n; i++) if (L[i] > 0) { c0x += g.cx(i); c0z += g.cz(i); cnt++; }
		if (cnt == 0) throw new IllegalStateException("zone too small for a continent");
		c0x /= cnt; c0z /= cnt;
		double thetaA = Math.PI + rng.uniform(-0.6, 0.6);         // the active margin faces the westerlies
		double uax = StrictMath.cos(thetaA), uaz = StrictMath.sin(thetaA), pex = -uaz, pez = uax;
		double[] sSide = new double[n];
		double[] rr = new double[cnt];
		int ri = 0;
		for (int i = 0; i < n; i++) {
			double dx = g.cx(i) - c0x, dz = g.cz(i) - c0z;
			sSide[i] = StrictMath.cos(StrictMath.atan2(dz, dx) - thetaA);
			if (L[i] > 0) rr[ri++] = Math.hypot(dx, dz);
		}
		double r0 = GuideMath.percentile(rr, cnt, 95);
		// a long peninsula and a deep bay
		double[][] pb = {{+1, 1.25, 1700}, {-1, -1.6, 1000}};
		double[] pbAngle = new double[2];
		int pbi = 0;
		for (double[] s : pb) {
			double a = thetaA + Math.PI + s[0] * rng.uniform(0.9, 1.4), amt = s[1], wid = s[2];
			pbAngle[pbi++] = a;
			double ux = StrictMath.cos(a), uz = StrictMath.sin(a);
			double[] f = new double[n];
			for (int i = 0; i < n; i++) {
				double dx = g.cx(i) - c0x, dz = g.cz(i) - c0z;
				double along = dx * ux + dz * uz, across = -dx * uz + dz * ux;
				f[i] = StrictMath.exp(-(across / wid) * (across / wid))
						* clamp((along - r0 * (amt > 0 ? 0.45 : 0.3)) / (r0 * 0.4), 0, 1.4) * (along < r0 + 6000 ? 1 : 0);
			}
			double[] w = g.warp(rng, f, 500, 2500);
			for (int i = 0; i < n; i++) L[i] += amt * w[i];
		}
		// fjords: tapering, wandering inlets on the active coast (several, uneven)
		double[] fj = new double[n];
		List<double[]> marks = new ArrayList<>();
		{
			boolean[] land0 = new boolean[n];
			for (int i = 0; i < n; i++) land0[i] = L[i] > 0;
			boolean[] er = g.erode(land0);
			int[] cand = IntStream.range(0, n).filter(i -> land0[i] && !er[i] && sSide[i] > 0.5 && sd[i] < -900).toArray();
			int want = FJORDS ? rng.nextInt(5, 9) : 0;
			List<double[]> picked = new ArrayList<>();
			for (int it = 0; it < 80 && picked.size() < want && cand.length > 0; it++) {
				int c = cand[rng.nextInt(0, cand.length)];
				double px = g.cx(c), pz = g.cz(c);
				double sep = rng.uniform(900, 2200);
				boolean near = false;
				for (double[] q : picked) if (Math.hypot(px - q[0], pz - q[1]) < sep) { near = true; break; }
				if (near) continue;
				picked.add(new double[]{px, pz});
				double ang = StrictMath.atan2(c0z - pz, c0x - px);
				int steps = (int) (rng.uniform(1200, 4200) / 30);
				double scale = 0.8 + 0.4 * rng.nextDouble();
				List<double[]> pts = new ArrayList<>();   // x, z, taper
				double qx = px, qz = pz;
				for (int k = 0; k < steps; k++) {
					ang += 0.09 * rng.gaussian();
					qx += 30 * StrictMath.cos(ang); qz += 30 * StrictMath.sin(ang);
					pts.add(new double[]{qx, qz, 1 - (double) k / steps});
					if (k > 20 && rng.nextDouble() < 0.02) {                 // side arm
						double b = ang + (rng.nextDouble() < 0.5 ? -1 : 1) * rng.uniform(0.6, 1.1), ax = qx, az = qz;
						int arm = (int) rng.uniform(15, 40);
						for (int kk = 0; kk < arm; kk++) {
							b += 0.1 * rng.gaussian();
							ax += 30 * StrictMath.cos(b); az += 30 * StrictMath.sin(b);
							pts.add(new double[]{ax, az, 0.5 * (1 - (double) k / steps)});
						}
					}
				}
				double[] mid = pts.get(Math.min(pts.size() - 1, steps / 4));
				marks.add(new double[]{0, mid[0], mid[1]});
				for (double[] p : pts) {
					double w = (60 + 180 * p[2]) * scale;
					int ix0 = (int) Math.floor((p[0] - w - g.x0) / g.c), ix1 = (int) Math.ceil((p[0] + w - g.x0) / g.c);
					int iz0 = (int) Math.floor((p[1] - w - g.z0) / g.c), iz1 = (int) Math.ceil((p[1] + w - g.z0) / g.c);
					for (int z = Math.max(0, iz0); z <= Math.min(g.nz - 1, iz1); z++)
						for (int x = Math.max(0, ix0); x <= Math.min(g.nx - 1, ix1); x++) {
							int i = z * g.nx + x;
							double d = Math.hypot(g.cx(i) - p[0], g.cz(i) - p[1]);
							fj[i] = Math.max(fj[i], 1 - smoothstep(0.6, 1.0, d / w));
						}
				}
			}
		}
		for (int i = 0; i < n; i++) if (fj[i] > 0.5) L[i] = Math.min(L[i], -0.4);
		boolean[] land = new boolean[n];
		for (int i = 0; i < n; i++) land[i] = L[i] > 0 && sd[i] < -400;
		{
			int[][] sz = new int[1][];
			int[] lab = g.label(land, sz);
			double minCells = 0.1e6 / (g.c * g.c);
			for (int i = 0; i < n; i++) if (land[i] && sz[0][lab[i]] < minCells) land[i] = false;
		}
		// a scatter of islands off the active coast (clustered, uneven sizes)
		{
			double[] isl = g.warp(rng, g.fbm(rng, 1400, 5, 0.6), 400, 1500);
			double p93 = GuideMath.percentile(isl, n, 93);
			boolean[] sea = new boolean[n];
			for (int i = 0; i < n; i++) sea[i] = !land[i];
			double[] seaw = g.edt(sea);
			for (int i = 0; i < n; i++) {
				double sw = seaw[i] * g.c;
				if (isl[i] > p93 && sw > 500 && sw < 3500 && sSide[i] > 0.2 && sd[i] < -450) land[i] = true;
			}
		}
		double[] dc = new double[n];
		{
			boolean[] sea = new boolean[n];
			for (int i = 0; i < n; i++) sea[i] = !land[i];
			double[] in = g.edt(land), out = g.edt(sea);
			for (int i = 0; i < n; i++) {
				dc[i] = in[i] * g.c - out[i] * g.c;     // + inland, - at sea
				if (fj[i] > 0.25) dc[i] = Math.min(dc[i], -1400 * smoothstep(0.25, 0.7, fj[i]));   // fjords stay open water
			}
		}

		// ---------------- mountains (erosion low), passes, hills; the game makes the actual peaks
		double[] ridgy = g.warp(rng, g.fbm(rng, 2500, 4), 600, 3000);
		for (int i = 0; i < n; i++) ridgy[i] = 0.5 + 0.5 * ridgy[i] / 0.3;
		double[] coastal = new double[n];
		for (int i = 0; i < n; i++) {
			double q = (dc[i] - 1800) / (900 * (0.8 + 0.4 * ridgy[i]));
			coastal[i] = FJORDS ? smoothstep(0.3, 0.7, sSide[i]) * StrictMath.exp(-q * q) : 0;   // v1 coastal range (v2: none)
		}
		double off = rng.uniform(-0.25, 0.25), ph = rng.uniform(0, 6);
		int nb = 300;
		double[] bx = new double[nb], bz = new double[nb];
		for (int k = 0; k < nb; k++) {
			double t = -0.9 + 1.8 * k / (nb - 1);
			double a = t * r0 * 0.95, p = (off + 0.12 * StrictMath.sin(t * 3 + ph)) * r0;
			bx[k] = c0x + a * uax + p * pex; bz[k] = c0z + a * uaz + p * pez;
		}
		double[] pd = new double[n];
		int[] pk = new int[n];
		IntStream.range(0, n).parallel().forEach(i -> {
			double x = g.cx(i), z = g.cz(i), best = Double.MAX_VALUE;
			int bi = 0;
			for (int k = 0; k < nb; k++) {
				double dx = x - bx[k], dz = z - bz[k], d2 = dx * dx + dz * dz;
				if (d2 < best) { best = d2; bi = k; }
			}
			pd[i] = Math.sqrt(best);
			pk[i] = bi;
		});
		double[] dBelt = g.warp(rng, pd, 700, 3000);
		double[] along = new double[n];
		for (int i = 0; i < n; i++) along[i] = ((g.cx(i) - c0x) * uax + (g.cz(i) - c0z) * uaz) / r0;
		double pass1 = rng.uniform(-0.45, -0.15), pass2 = rng.uniform(0.1, 0.4);   // v1 passes; v2 marks two ridge points instead
		for (double pass : new double[]{pass1, pass2}) {
			double t = pass / 0.95, a = t * r0 * 0.95, p = (off + 0.12 * StrictMath.sin(t * 3 + ph)) * r0;
			marks.add(new double[]{1, c0x + a * uax + p * pex, c0z + a * uaz + p * pez});
		}
		double[] massifF = g.warp(rng, g.fbm(rng, 3000, 4), 500, 2000);
		double[] main = new double[n], mount = new double[n], massifA = new double[n];
		for (int i = 0; i < n; i++) {
			double passm = 1;                                   // v2: a low ridge needs no passes
			main[i] = StrictMath.exp(-sq(dBelt[i] / (1500 * (0.7 + 0.6 * ridgy[i])))) * passm
					* smoothstep(-0.95, -0.6, along[i]) * (1 - smoothstep(0.55, 0.85, along[i]));
			double massif = Math.max(0, massifF[i] - 0.55) * 2.5 * (Math.abs(along[i]) < 0.5 ? 1 : 0) * (dBelt[i] > 3500 ? 1 : 0);
			massifA[i] = clamp(massif, 0, 1);
			mount[i] = clamp(Math.max(Math.max(main[i], coastal[i]), massif), 0, 1);
		}
		// ---------------- the landmark range: the end of the island farthest (in angle) from the peninsula and the bay
		double[] range = new double[n], rangeSoft = new double[n];
		{
			double[] cand = {thetaA, thetaA + Math.PI, thetaA + Math.PI / 2, thetaA - Math.PI / 2};
			double bestScore = -1, dir = cand[0];
			double jitter = rng.nextDouble();
			for (int k = 0; k < cand.length; k++) {
				double sc = Double.MAX_VALUE;
				for (double pa : pbAngle) sc = Math.min(sc, Math.abs(Math.IEEEremainder(cand[k] - pa, 2 * Math.PI)));
				sc += 1e-3 * ((k + jitter * 4) % 4);              // the seed breaks ties
				if (sc > bestScore) { bestScore = sc; dir = cand[k]; }
			}
			double dx0 = StrictMath.cos(dir), dz0 = StrictMath.sin(dir);
			double len = rng.uniform(RANGE_LEN_MIN, RANGE_LEN_MAX), half = rng.uniform(RANGE_W_MIN, RANGE_W_MAX) / 2;
			// centre: RANGE_AT of the way out, pulled in until it is deep enough inland
			double at = RANGE_AT * r0, cx = c0x + dx0 * at, cz = c0z + dz0 * at;
			for (int it = 0; it < 20; it++) {
				int ix = (int) ((cx - g.x0) / g.c), iz = (int) ((cz - g.z0) / g.c);
				if (ix >= 0 && iz >= 0 && ix < g.nx && iz < g.nz && dc[iz * g.nx + ix] > half + 1500) break;
				at *= 0.9; cx = c0x + dx0 * at; cz = c0z + dz0 * at;
			}
			double ax = -dz0, az = dx0;                              // the range runs across that end
			// card v2 (11-24 review): not a drawn band. A curved crest line; along it a 1D noise gives peaks and saddles and the width
			// varies; the ends taper lower and narrower; a few spurs branch off at an angle. The relief itself comes from the
			// vanilla mountain noise (low erosion + jaggedness); the guide only gives a base that rises and falls along the crest.
			int nc = 160;
			double[] crx = new double[nc], crz = new double[nc], crH = new double[nc], crW = new double[nc];
			double bend = rng.uniform(-0.12, 0.12) * len, bendPh = rng.uniform(0, Math.PI);
			double[] n1 = noise1d(rng, nc, 11), n2 = noise1d(rng, nc, 5), n3 = noise1d(rng, nc, 7);
			double[] onLand = new double[nc];
			for (int k = 0; k < nc; k++) {
				double t = (double) k / (nc - 1), u = (t - 0.5) * len;
				double lateral = bend * StrictMath.sin(Math.PI * t + bendPh) + 0.06 * len * n3[k];
				crx[k] = cx + ax * u + dx0 * lateral; crz[k] = cz + az * u + dz0 * lateral;
				int ix = (int) ((crx[k] - g.x0) / g.c), iz = (int) ((crz[k] - g.z0) / g.c);
				double dck = ix >= 0 && iz >= 0 && ix < g.nx && iz < g.nz ? dc[iz * g.nx + ix] : -1e4;
				onLand[k] = smoothstep(600, 1800, dck);                     // the crest fades out before the coast
			}
			// peaks by construction (designer 11-25): 3-5 peak sites along the high, on-land part of the crest, random spacing and
			// height, saddles between them; a light 1D noise on top
			int lo = -1, hi = -1;
			for (int k = 0; k < nc; k++) {
				double t = (double) k / (nc - 1);
				if (onLand[k] * smoothstep(0, 0.28, Math.min(t, 1 - t)) > 0.85) { if (lo < 0) lo = k; hi = k; }
			}
			if (lo < 0) { lo = nc / 4; hi = nc * 3 / 4; }
			int npk = rng.nextInt(3, 6);
			double[] pkAt = new double[npk], pkH = new double[npk];
			{
				double span = hi - lo, gap = span / npk;
				for (int q = 0; q < npk; q++) {
					pkAt[q] = lo + gap * (q + 0.5) + rng.uniform(-0.25, 0.25) * gap;   // spacing random, never closer than half a gap
					pkH[q] = rng.uniform(0.85, 1.0);
				}
			}
			double pkSigma = Math.max(2.0, (hi - lo) / (double) npk * 0.28);
			for (int k = 0; k < nc; k++) {
				double t = (double) k / (nc - 1);
				double env = smoothstep(0, 0.28, Math.min(t, 1 - t)) * onLand[k];   // ends (and any part near the coast) lower and narrower
				double bump = 0;
				for (int q = 0; q < npk; q++) bump = Math.max(bump, pkH[q] * StrictMath.exp(-sq((k - pkAt[q]) / pkSigma)));
				crH[k] = env * clamp(0.36 + 0.64 * bump + 0.06 * n1[k], 0.2, 1.0);   // peaks and saddles by construction            // peaks and saddles along the crest
				crW[k] = half * (0.9 + 0.85 * env) * (0.85 + 0.35 * n2[k]);      // width varies along the crest
			}
			List<double[]> spurs = new ArrayList<>();                          // {x0, z0, x1, z1, height, width}
			int nsp = rng.nextInt(3, 6);
			for (int q = 0; q < nsp; q++) {
				int k = rng.nextInt(nc / 5, nc * 4 / 5);
				double ang = dir + (rng.nextDouble() < 0.5 ? Math.PI : 0) + rng.uniform(-0.55, 0.55);   // off either flank, at an angle
				double sl = rng.uniform(1500, 3000);
				double sx = crx[k] + StrictMath.cos(ang) * sl, sz = crz[k] + StrictMath.sin(ang) * sl;
				spurs.add(new double[]{crx[k], crz[k], sx, sz, crH[k] * rng.uniform(0.55, 0.8), crW[k] * rng.uniform(0.35, 0.55)});
			}
			double[] rangeRaw = new double[n];
			IntStream.range(0, n).parallel().forEach(i -> {
				double x = g.cx(i), z = g.cz(i), best = Double.MAX_VALUE, bh = 0, bw = 1;
				for (int k = 0; k + 1 < nc; k++) {
					double ex = crx[k + 1] - crx[k], ez = crz[k + 1] - crz[k], l2 = ex * ex + ez * ez;
					double tt = l2 <= 0 ? 0 : clamp(((x - crx[k]) * ex + (z - crz[k]) * ez) / l2, 0, 1);
					double dx = x - crx[k] - tt * ex, dz = z - crz[k] - tt * ez, d2 = dx * dx + dz * dz;
					if (d2 < best) { best = d2; bh = crH[k] + (crH[k + 1] - crH[k]) * tt; bw = crW[k] + (crW[k + 1] - crW[k]) * tt; }
				}
				double r = bh * StrictMath.exp(-best / (bw * bw));
				for (double[] sp : spurs) {
					double ex = sp[2] - sp[0], ez = sp[3] - sp[1], l2 = ex * ex + ez * ez;
					double tt = clamp(((x - sp[0]) * ex + (z - sp[1]) * ez) / l2, 0, 1);
					double dx = x - sp[0] - tt * ex, dz = z - sp[1] - tt * ez, w = sp[5] * (1 - 0.6 * tt);
					r = Math.max(r, sp[4] * (1 - 0.7 * tt) * StrictMath.exp(-(dx * dx + dz * dz) / (w * w)));
				}
				rangeRaw[i] = r;
			});
			double[] rw = g.warp(rng, rangeRaw, 300, 1500);          // ragged edges
			for (int i = 0; i < n; i++) {
				range[i] = dc[i] > 0 ? rw[i] : 0;
				rangeSoft[i] = range[i];
			}
			for (int k = 0; k < nc; k += 4) marks.add(new double[]{3, crx[k], crz[k], crW[k]});   // crest points for the checks
			marks.add(new double[]{2, cx, cz});
		}
		for (int i = 0; i < n; i++) mount[i] = Math.max(mount[i], range[i]);
		double[] eroF = g.fbm(rng, 4000, 3);
		float[] ero = new float[n];
		for (int i = 0; i < n; i++)                                // 0.38 plains .. HILL_ERO on the ridge crest: rounded hills, no peaks
			ero[i] = (float) Math.min(0.38 - (0.38 - HILL_ERO) * Math.max(main[i], 0.5 * massifA[i]) + 0.12 * eroF[i] * (1 - mount[i]),
					rangeErosion(range[i]));   // the landmark range: v1 core erosion -0.92 where the crest is strong

		// ---------------- wind and climate biases (westerlies: wet windward, dry lee)
		double[] relief = new double[n];
		for (int i = 0; i < n; i++) relief[i] = 150 * main[i] + 95 * coastal[i];
		double[] shadow = new double[n];
		int reach = (int) (9000 / g.c);
		IntStream.range(0, g.nz).parallel().forEach(z -> {
			for (int x = 0; x < g.nx; x++) {
				double lee = 0;
				for (int s = 1; s < reach && x - s >= 0; s += 3) lee = Math.max(lee, relief[z * g.nx + x - s]);
				shadow[z * g.nx + x] = clamp((lee - relief[z * g.nx + x]) / 120, 0, 1);
			}
		});
		double lzMin = Double.MAX_VALUE, lzMax = -Double.MAX_VALUE;
		for (int i = 0; i < n; i++) if (land[i]) { lzMin = Math.min(lzMin, g.cz(i)); lzMax = Math.max(lzMax, g.cz(i)); }
		float[] tb = new float[n], vb = new float[n];
		double[] humF = g.fbm(rng, 5000, 3);
		for (int i = 0; i < n; i++) {
			double lat = (g.cz(i) - lzMin) / (lzMax - lzMin + 1);
			double t = -0.22 + 0.45 * lat;
			// v2: wet north (forest), drying southward (forest steppe, then temperate grassland); the vanilla noise adds the patchwork
			double v = 0.06 - 0.50 * lat + 0.10 * humF[i] + 0.04 * StrictMath.exp(-Math.max(0, dc[i]) / 3000);
			double dry = smoothstep(-0.22, -0.38, v);                  // dry ground stays temperate (user 11-23: temperate grassland)
			tb[i] = (float) (t * (1 - dry) + Math.min(t, -0.12) * dry);
			vb[i] = (float) v;
		}

		// ---------------- an inland plateau in the lee: lifted ground with an escarpment, so rivers run high
		double[] core = new double[n];
		int coreN = 0;
		for (int i = 0; i < n; i++) { core[i] = shadow[i] > 0.25 && dc[i] > 2600 ? 1 : 0; coreN += (int) core[i]; }
		if (coreN * g.c * g.c / 1e6 < 20)                          // v2: no clear rain shadow behind a low ridge: south of it
			for (int i = 0; i < n; i++) core[i] = dc[i] > 2600 && pd[i] > 2500 && pd[i] < 7000 && g.cz(i) > bz[pk[i]] ? 1 : 0;
		core = g.gaussian(g.warp(rng, core, 900, 4000), TABLE_SIGMA);
		double[] plF = g.fbm(rng, 2500, 3);
		float[] lift = new float[n];
		for (int i = 0; i < n; i++)                                // tableland + the ridge and the swells (all in blocks, read by the offset)
			lift[i] = (float) (TABLE_LIFT * smoothstep(0.35, 0.6, core[i] + 0.15 * plF[i]) * (1 - mount[i])
					+ HILL_LIFT * main[i] + MASSIF_LIFT * massifA[i] + RANGE_LIFT * Math.pow(smoothstep(0.35, 1.0, rangeSoft[i]), 1.3));

		// ---------------- trunk rivers on a guide elevation (tilt to the passive coast + mountains)
		double[] gelF = g.fbm(rng, 1200, 4);
		double[] gel = new double[n];
		for (int i = 0; i < n; i++)
			gel[i] = 4 + 30 * smoothstep(-1.0, 0.9, along[i]) + 60 * mount[i] + 90 * range[i] + 6 * (1 - StrictMath.exp(-Math.max(0, dc[i]) / 1500))
					+ 3 * gelF[i] + lift[i];
		int[] down = new int[n];
		Arrays.fill(down, -1);
		boolean[] vis = new boolean[n];
		for (int i = 0; i < n; i++) vis[i] = !land[i];
		Heap heap = new Heap(n);
		for (int i = 0; i < n; i++) {
			if (!land[i]) continue;
			int zz = i / g.nx, xx = i % g.nx;
			for (int[] d : DIRS) {
				int z2 = zz + d[0], x2 = xx + d[1];
				if (z2 >= 0 && z2 < g.nz && x2 >= 0 && x2 < g.nx && !land[z2 * g.nx + x2]) {
					heap.push(gel[i], i); vis[i] = true; down[i] = z2 * g.nx + x2; break;
				}
			}
		}
		int[] order = new int[n];
		int on = 0;
		while (heap.size > 0) {
			double e = heap.topKey();
			int i = heap.pop();
			order[on++] = i;
			int zz = i / g.nx, xx = i % g.nx;
			for (int[] d : DIRS) {
				int z2 = zz + d[0], x2 = xx + d[1];
				if (z2 >= 0 && z2 < g.nz && x2 >= 0 && x2 < g.nx) {
					int j = z2 * g.nx + x2;
					if (!vis[j]) { vis[j] = true; down[j] = i; heap.push(Math.max(gel[j], e + 1e-3), j); }
				}
			}
		}
		double cellKm2 = g.c * g.c / 1e6;
		double[] acc = new double[n];
		for (int i = 0; i < n; i++) acc[i] = (1 + 1.4 * smoothstep(5, 60, relief[i]) - 0.7 * shadow[i]) * cellKm2;
		for (int k = on - 1; k >= 0; k--) {
			int i = order[k], j = down[i];
			if (j >= 0 && land[j]) acc[j] += acc[i];
		}
		boolean[] riv = new boolean[n];
		for (int i = 0; i < n; i++) riv[i] = land[i] && acc[i] >= A_MIN && gel[i] < GEL_MAX;
		List<ContinentLakePlan> lakePlans = version >= 3
				? ContinentHydrologyBuilder.plan(seed, g, land, riv, down, gel, acc, dc, ero) : List.of();
		int[] rc = IntStream.range(0, n).filter(i -> riv[i]).toArray();

		// guide erosion off the wetlands stays at or below WET_GUIDE_MAX: the shaping reads anything above it as wetland
		for (int i = 0; i < n; i++) ero[i] = (float) Math.min(ero[i], WET_GUIDE_MAX);
		// ---------------- wetlands (card v2 4b, Polesie-like): inland, low-lying, near rivers, on flat ground; noise shapes
		if (WETLANDS) {
			double[] toRiver = g.edt(invert(riv));
			double[] lowGel = new double[n];
			int ln = 0;
			for (int i = 0; i < n; i++) if (land[i]) lowGel[ln++] = gel[i];
			double gelP = GuideMath.percentile(lowGel, ln, WET_GEL_PCT);
			double[] cand = new double[n];
			for (int i = 0; i < n; i++)
				cand[i] = land[i] && dc[i] > WET_COAST && mount[i] < 0.05 && lift[i] < 2 && gel[i] < gelP && toRiver[i] * g.c < WET_RIVER ? 1 : 0;
			cand = g.gaussian(cand, 3);                              // soft footprint (no straight cut along the criteria)
			double[] wf = g.warp(rng, g.fbm(rng, 1400, 4, 0.55), 350, 1600);
			double[] score = new double[n];
			int cn = 0;
			for (int i = 0; i < n; i++) if (cand[i] > 0.5) score[cn++] = wf[i];
			if (cn > 0) {
				// threshold so the wetlands cover about WET_SHARE of the land (all candidates if there are fewer)
				double share = Math.min(1.0, WET_SHARE * ln / cn);
				double thr = GuideMath.percentile(score, cn, 100 * (1 - share));
				for (int i = 0; i < n; i++) {
					double wet = smoothstep(thr - WET_EDGE, thr + WET_EDGE, wf[i]) * smoothstep(0.4, 0.6, cand[i]);
					if (wet > 0) ero[i] = (float) (ero[i] + (WET_ERO - ero[i]) * wet);
				}
			}
		}

		float[] dcOut = new float[n];
		for (int i = 0; i < n; i++) dcOut[i] = (float) (dc[i] + (dc[i] > 300 ? 2500 * range[i] : 0));   // only the landmark range reads further inland
		float[] slide = new float[n];
		for (int i = 0; i < n; i++) slide[i] = (float) (RANGE_SLIDE * smoothstep(0.1, 0.5, rangeSoft[i]));
		Stage1 st = new Stage1(version, lakePlans, seed, xs.clone(), zs.clone(), g, rng, dcOut, ero, vb, tb, lift, slide, gel, acc, land, riv, down, order, on, rc);
		st.landmarks.addAll(marks);
		return st;
	}

	private static double sq(double v) { return v * v; }

	/** Landmark range erosion by crest strength r: plains to vanilla's band 2 (-0.375..-0.2225: forested slopes) over a wide flank,
	 *  then the v1 core -0.92 (peaks, snow) only where the crest is strong. */
	static double rangeErosion(double r) {
		if (r < 0.12) return 0.38 + (-0.26 - 0.38) * smoothstep(0.02, 0.12, r);
		if (r < 0.25) return -0.26 - 0.10 * (r - 0.12) / 0.13;
		return -0.36 + (-0.92 + 0.36) * smoothstep(0.25, 0.42, r);
	}

	/** Smooth 1D noise of n samples, about {@code waves} bumps over the length, roughly -1..1 (Catmull-Rom over gaussians). */
	static double[] noise1d(Rng r, int n, int waves) {
		double[] lat = new double[waves + 4];
		for (int i = 0; i < lat.length; i++) lat[i] = r.gaussian() * 0.75;
		double[] o = new double[n];
		for (int k = 0; k < n; k++) {
			double f = 1 + (double) k / (n - 1) * waves;
			int i = (int) f;
			double t = f - i, t2 = t * t, t3 = t2 * t;
			double a = lat[i - 1], b = lat[i], c = lat[i + 1], d = lat[Math.min(i + 2, lat.length - 1)];
			o[k] = clamp(0.5 * (2 * b + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t2 + (-a + 3 * b - 3 * c + d) * t3), -1, 1);
		}
		return o;
	}

	private static boolean[] invert(boolean[] m) {
		boolean[] o = new boolean[m.length];
		for (int i = 0; i < m.length; i++) o[i] = !m[i];
		return o;
	}

	/** Min-heap on (key, index), ties by index (like Python's tuple heap). */
	static final class Heap {
		final double[] k;
		final int[] v;
		int size;

		Heap(int cap) { k = new double[cap + 1]; v = new int[cap + 1]; }

		boolean less(int a, int b) { return k[a] < k[b] || (k[a] == k[b] && v[a] < v[b]); }

		void swap(int a, int b) {
			double t = k[a]; k[a] = k[b]; k[b] = t;
			int u = v[a]; v[a] = v[b]; v[b] = u;
		}

		void push(double key, int val) {
			int i = size++;
			k[i] = key; v[i] = val;
			while (i > 0) {
				int p = (i - 1) >> 1;
				if (!less(i, p)) break;
				swap(i, p); i = p;
			}
		}

		double topKey() { return k[0]; }

		int pop() {
			int r = v[0];
			size--;
			k[0] = k[size]; v[0] = v[size];
			int i = 0;
			while (true) {
				int l = 2 * i + 1, rr = l + 1, m = i;
				if (l < size && less(l, m)) m = l;
				if (rr < size && less(rr, m)) m = rr;
				if (m == i) break;
				swap(i, m); i = m;
			}
			return r;
		}
	}

	static ContinentGuide finish(Stage1 s, int[] ground) {
		return finish(s, ground, null);
	}

	private static ContinentGuide finish(Stage1 s, int[] ground, Ground survey) {
		Grid g = s.g;
		int n = g.n;
		int[] rc = s.rc;
		int m = rc.length;
		// ground along the river, smoothed: the 30th percentile within 400 blocks (one noise dip must not drop a whole river)
		double[] tc = new double[n];
		Arrays.fill(tc, 1e9);
		{
			int rad = (int) Math.ceil(LEVEL_RADIUS / g.c);
			int[] where = new int[n];
			Arrays.fill(where, -1);
			for (int k = 0; k < m; k++) where[rc[k]] = k;
			double[] buf = new double[(2 * rad + 1) * (2 * rad + 1)];
			for (int k = 0; k < m; k++) {
				int i = rc[k], zz = i / g.nx, xx = i % g.nx, c = 0;
				for (int dz = -rad; dz <= rad; dz++)
					for (int dx = -rad; dx <= rad; dx++) {
						int z2 = zz + dz, x2 = xx + dx;
						if (z2 < 0 || z2 >= g.nz || x2 < 0 || x2 >= g.nx) continue;
						int j = z2 * g.nx + x2, q = where[j];
						if (q < 0) continue;
						if (Math.hypot(dx * g.c, dz * g.c) > LEVEL_RADIUS) continue;
						buf[c++] = ground[q];
					}
				tc[i] = GuideMath.percentile(buf, c, LEVEL_PCT);
			}
		}
		double[] wc = new double[n], win = new double[n];
		Arrays.fill(win, 1e9);
		for (int k = s.orderLen - 1; k >= 0; k--) {          // upstream first: never rising downstream
			int i = s.order[k];
			if (!s.riv[i]) continue;
			wc[i] = Math.max(SEA, Math.floor(Math.min(tc[i] - LEVEL_DROP, win[i])));
			int j = s.down[i];
			if (j >= 0 && s.riv[j]) win[j] = Math.min(win[j], wc[i]);
		}
		ContinentLake[] lakes = s.version >= 3 ? ContinentHydrologyBuilder.finish(s, ground, wc) : new ContinentLake[0];
		int[] kids = new int[n];
		for (int i : rc) if (s.down[i] >= 0 && s.riv[s.down[i]]) kids[s.down[i]]++;

		Rng rng = s.rng;
		double[] wx = g.fbm(rng, 1500, 2), wz = g.fbm(rng, 1500, 2);   // meander warp fields: long, gentle bends
		List<float[]> reaches = new ArrayList<>();   // per reach: x, z, width, level interleaved
		for (int i : rc) {
			if (kids[i] == 1) continue;
			List<Integer> chain = new ArrayList<>();
			chain.add(i);
			int j = s.down[i];
			boolean broke = false;
			while (j >= 0 && s.riv[j]) {
				chain.add(j);
				if (kids[j] != 1) { broke = true; break; }
				j = s.down[j];
			}
			if (!broke && j >= 0) chain.add(j);                 // the mouth: one cell into the sea
			int cl = chain.size();
			double[] px = new double[cl], pz = new double[cl];
			for (int k = 0; k < cl; k++) { px[k] = g.cx(chain.get(k)); pz[k] = g.cz(chain.get(k)); }
			if (cl >= 5) {                                        // 7-point moving average, ends pinned (reaches meet at confluences)
				double[] sx = new double[cl], sz = new double[cl];
				for (int k = 0; k < cl; k++) {
					double ax = 0, az = 0;
					for (int q = -3; q <= 3; q++) { int kk = Math.max(0, Math.min(cl - 1, k + q)); ax += px[kk]; az += pz[kk]; }
					sx[k] = ax / 7; sz[k] = az / 7;
				}
				sx[0] = px[0]; sz[0] = pz[0]; sx[cl - 1] = px[cl - 1]; sz[cl - 1] = pz[cl - 1];
				px = sx; pz = sz;
			}
			// sample every ~4 blocks with width and level of the upstream cell of each step
			List<double[]> pts = new ArrayList<>();
			for (int k = 0; k + 1 < cl; k++) {
				int ca = chain.get(k);
				double len = Math.hypot(px[k + 1] - px[k], pz[k + 1] - pz[k]);
				int ns = Math.max(2, (int) (len / STEP));
				double w = W0 + W1 * Math.sqrt(s.acc[ca]);
				int cb = chain.get(k + 1);
				for (int q = (k == 0 ? 0 : 1); q < ns; q++) {
					double t = (double) q / (ns - 1), width = w, level = wc[ca];
					if (s.version >= 3) {
						double nextCatchment = s.land[cb] ? s.acc[cb] : s.acc[ca];
						width = ContinentShaping.waterWidth(s.acc[ca] + (nextCatchment - s.acc[ca]) * t);
						double nextLevel = s.riv[cb] ? wc[cb] : SEA;
						level = Math.floor(wc[ca] + (nextLevel - wc[ca]) * t);
					}
					pts.add(new double[]{px[k] + (px[k + 1] - px[k]) * t, pz[k] + (pz[k + 1] - pz[k]) * t, width, level});
				}
			}
			if (pts.size() < 2) continue;
			// meanders: offset from smooth fields sampled continuously; amplitude by position only (reaches bend together where they meet)
			for (double[] p : pts) {
				double fz = (p[1] - g.z0) / g.c - 0.5, fx = (p[0] - g.x0) / g.c - 0.5;
				double amp = MEANDER * (1 - smoothstep(30, 60, g.bilinear(s.gel, fz, fx)));
				double ox = amp * g.bilinear(wx, fz, fx) / MEANDER_FIELD_STD, oz = amp * g.bilinear(wz, fz, fx) / MEANDER_FIELD_STD;
				double l = Math.hypot(ox, oz);
				if (l > amp && l > 0) { ox *= amp / l; oz *= amp / l; }
				p[0] += ox; p[1] += oz;
			}
			if (s.version >= 4 && !broke && j >= 0 && !s.land[j])
				extendMouth(s.noRivers, pts);
			// re-densify after the bends: no two neighbours more than STEP apart
			List<double[]> out = new ArrayList<>();
			out.add(pts.get(0));
			for (int k = 1; k < pts.size(); k++) {
				double[] a = pts.get(k - 1), b = pts.get(k);
				double gap = Math.hypot(b[0] - a[0], b[1] - a[1]);
				if (gap > STEP) {
					int ins = (int) Math.ceil(gap / STEP) - 1;
					for (int q = 1; q <= ins; q++) {
						double t = (double) q / (ins + 1);
						out.add(new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, b[2], t < 0.5 ? Math.max(a[3], b[3]) : b[3]});
					}
				}
				out.add(b);
			}
			// light smoothing of the bent course (ends pinned at the confluences): removes the few kinks over 90 degrees
			for (int pass = 0; pass < SMOOTH_PASSES; pass++) {
				double[][] prev = new double[out.size()][];
				for (int k = 0; k < prev.length; k++) prev[k] = out.get(k).clone();
				for (int k = 1; k + 1 < prev.length; k++) {
					out.get(k)[0] = 0.25 * prev[k - 1][0] + 0.5 * prev[k][0] + 0.25 * prev[k + 1][0];
					out.get(k)[1] = 0.25 * prev[k - 1][1] + 0.5 * prev[k][1] + 0.25 * prev[k + 1][1];
				}
			}
			float[] r = new float[out.size() * 4];
			for (int k = 0; k < out.size(); k++) {
				double[] p = out.get(k);
				r[4 * k] = (float) p[0]; r[4 * k + 1] = (float) p[1]; r[4 * k + 2] = (float) p[2]; r[4 * k + 3] = (float) p[3];
			}
			reaches.add(r);
		}
		int total = 0;
		for (float[] r : reaches) total += r.length / 4;
		float[] rx = new float[total], rz = new float[total], rw = new float[total], rl = new float[total];
		int[] reachStart = new int[reaches.size() + 1];
		int o = 0;
		for (int k = 0; k < reaches.size(); k++) {
			float[] r = reaches.get(k);
			reachStart[k] = o;
			for (int q = 0; q < r.length / 4; q++, o++) { rx[o] = r[4 * q]; rz[o] = r[4 * q + 1]; rw[o] = r[4 * q + 2]; rl[o] = r[4 * q + 3]; }
		}
		reachStart[reaches.size()] = o;
		if (s.version >= 3) ContinentHydrologyBuilder.joinLakeLevels(lakes, rx, rz, rw, rl, reachStart);
		return new ContinentGuide(s.version, s.seed, s.xs, s.zs, g.x0, g.z0, g.nx, g.nz, (float) g.c, s.dcOut, s.ero, s.vb, s.tb, s.lift, s.slide, rx, rz, rw, rl, reachStart, lakes, null, true, survey);
	}
}
