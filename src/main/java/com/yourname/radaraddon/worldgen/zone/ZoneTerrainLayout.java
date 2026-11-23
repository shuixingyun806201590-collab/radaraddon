package com.yourname.radaraddon.worldgen.zone;

import java.util.SplittableRandom;

/**
 * TERR-1 (user 11-23): where the single campaign zone's super-continent goes, as a pure function of the world seed, so the
 * terrain knows it before any chunk exists (the spawn is not chosen yet at that point; vanilla puts it near the origin).
 * <ul>
 * <li>Irregular 12-gon (the campaign region format keeps 12 vertices): vertex i at angle 30 i deg, radius R (0.88 + 0.24 u).</li>
 * <li>Area about the four old zones together (CampaignRuntime: 4 x 12-gons, r 6200..7800, ~590 km2): R from 3 R^2 = 590 km2.</li>
 * <li>Quadrant picked from the seed; the polygon is pushed out along that diagonal until its nearest edge is 5 km from the
 * origin (PL-028 problem 2 "离出生点 5 km"); the sea band reaches 256 blocks outside the edge, so spawn chunks (vanilla puts
 * the spawn near the origin) stay untouched.</li>
 * </ul>
 * Written to the world's zone file on first start; later changes to this function never move an existing world's zone.
 */
public final class ZoneTerrainLayout {
	public static final double TARGET_AREA = 590e6;      // square blocks
	public static final double ORIGIN_GAP = 5000;        // nearest edge from (0, 0)
	public static final int POINTS = 12;
	private static final long SALT = 0x7E44A0_5EEDL;

	private ZoneTerrainLayout() {}

	public static ZoneTerrainShape forSeed(long seed) {
		SplittableRandom r = new SplittableRandom(seed ^ SALT);
		int quadrant = r.nextInt(4);
		double[] radius = new double[POINTS];
		for (int i = 0; i < POINTS; i++) radius[i] = 0.88 + 0.24 * r.nextDouble();
		double sum = 0;
		for (int i = 0; i < POINTS; i++) sum += radius[i] * radius[(i + 1) % POINTS];
		double scale = Math.sqrt(TARGET_AREA / (0.5 * Math.sin(Math.PI * 2 / POINTS) * sum));
		double ux = (quadrant & 1) == 0 ? Math.sqrt(0.5) : -Math.sqrt(0.5), uz = (quadrant & 2) == 0 ? Math.sqrt(0.5) : -Math.sqrt(0.5);
		double lo = 0, hi = 4 * scale;                      // centre distance: bisect until origin depth = -gap
		for (int it = 0; it < 60; it++) {
			double mid = (lo + hi) / 2;
			if (-shape(radius, scale, ux * mid, uz * mid).depth(0, 0) < ORIGIN_GAP) lo = mid; else hi = mid;
		}
		return shape(radius, scale, ux * hi, uz * hi);
	}

	private static ZoneTerrainShape shape(double[] radius, double scale, double cx, double cz) {
		double[] xs = new double[POINTS], zs = new double[POINTS];
		for (int i = 0; i < POINTS; i++) {
			double a = Math.PI * 2 * i / POINTS;
			xs[i] = Math.round(cx + Math.cos(a) * radius[i] * scale);
			zs[i] = Math.round(cz + Math.sin(a) * radius[i] * scale);
		}
		return new ZoneTerrainShape(xs, zs);
	}
}
