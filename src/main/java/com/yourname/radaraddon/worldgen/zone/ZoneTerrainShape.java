package com.yourname.radaraddon.worldgen.zone;

import java.util.Arrays;

/**
 * TERR-0/1: the zone whose terrain is swapped, an immutable simple polygon (any shape, not only a triangle; user 11-23
 * "不一定是必须是3角形 不规则也行"). Read on world-gen threads without locks.
 * <p>Weight t: 0 outside the polygon and on its edges, 1 deeper inside than the band, smoothstep in between; the band lies
 * inside the polygon so the ground outside it is exactly vanilla. Depth = exact signed distance to the boundary (positive
 * inside). The noise chunk asks for the same column many times, so depth is cached per thread for the current chunk column
 * grid (thread-confined, nothing shared is written).
 */
public final class ZoneTerrainShape {
	public static final double DEFAULT_BAND = 256.0;
	/** How far one density array can reach from its first point (vanilla: a cell or a column; 2 chunks of slack). */
	public static final double ARRAY_REACH = 32.0;

	private final double[] xs, zs;
	private final double minX, maxX, minZ, maxZ;
	/** Band from the world's zone file, or NaN when the file leaves it to the density function. */
	private final double band;
	private final ThreadLocal<ColumnCache> cache = ThreadLocal.withInitial(ColumnCache::new);

	public ZoneTerrainShape(double[] xs, double[] zs, double band) {
		if (xs.length != zs.length || xs.length < 3) throw new IllegalArgumentException("zone needs 3+ points");
		double area = 0;
		for (int i = 0, j = xs.length - 1; i < xs.length; j = i++) area += xs[j] * zs[i] - xs[i] * zs[j];
		if (Math.abs(area) < 2.0) throw new IllegalArgumentException("degenerate zone polygon");
		this.xs = xs.clone();
		this.zs = zs.clone();
		minX = Arrays.stream(xs).min().getAsDouble(); maxX = Arrays.stream(xs).max().getAsDouble();
		minZ = Arrays.stream(zs).min().getAsDouble(); maxZ = Arrays.stream(zs).max().getAsDouble();
		this.band = band;
	}

	/** Triangle convenience (TERR-0 tests). */
	public ZoneTerrainShape(double ax, double az, double bx, double bz, double cx, double cz, double band) {
		this(new double[]{ax, bx, cx}, new double[]{az, bz, cz}, band);
	}

	public int size() { return xs.length; }
	public double x(int i) { return xs[i]; }
	public double z(int i) { return zs[i]; }

	/** Polygon area in square blocks. */
	public double area() {
		double a = 0;
		for (int i = 0, j = xs.length - 1; i < xs.length; j = i++) a += xs[j] * zs[i] - xs[i] * zs[j];
		return Math.abs(a) / 2;
	}

	/** Exact signed distance to the boundary: positive inside, negative outside. */
	public double depth(double x, double z) {
		boolean in = false;
		double best = Double.MAX_VALUE;
		for (int i = 0, j = xs.length - 1; i < xs.length; j = i++) {
			double ax = xs[j], az = zs[j], bx = xs[i], bz = zs[i];
			if ((bz > z) != (az > z) && x < (ax - bx) * (z - bz) / (az - bz) + bx) in = !in;
			double dx = bx - ax, dz = bz - az, len2 = dx * dx + dz * dz;
			double s = len2 > 0 ? Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / len2)) : 0;
			double ex = ax + s * dx - x, ez = az + s * dz - z, d2 = ex * ex + ez * ez;
			if (d2 < best) best = d2;
		}
		double d = Math.sqrt(best);
		return in ? d : -d;
	}

	/** Depth of a block column, cached per thread for the 16x16 column grid it was last asked about. */
	private double columnDepth(int x, int z) {
		ColumnCache c = cache.get();
		int cx = x >> 4, cz = z >> 4;
		if (cx != c.cx || cz != c.cz || !c.valid) { c.cx = cx; c.cz = cz; c.valid = true; Arrays.fill(c.d, Double.NaN); }
		int i = ((x & 15) << 4) | (z & 15);
		double d = c.d[i];
		if (Double.isNaN(d)) c.d[i] = d = depth(x, z);
		return d;
	}

	/** The band to use: the zone file's when it has one, else the density function's. */
	public double band(double fallback) {
		return band > 0 ? band : fallback;
	}

	/** Weight t in [0, 1]; exactly 0 outside the polygon (cheap box reject first). */
	public double weight(int x, int z, double band) {
		if (x <= minX || x >= maxX || z <= minZ || z >= maxZ) return 0.0;
		double d = columnDepth(x, z);
		if (d <= 0.0) return 0.0;
		if (d >= band) return 1.0;
		double s = d / band;
		return s * s * (3.0 - 2.0 * s);
	}

	/** True when (x, z) is outside the polygon by more than {@code margin} (inner terrain never needed there). */
	public boolean farOutside(int x, int z, double margin) {
		if (x < minX - margin || x > maxX + margin || z < minZ - margin || z > maxZ + margin) return true;
		return columnDepth(x, z) < -margin;
	}

	/** True when (x, z) is deeper inside than band + margin (outer terrain never needed there). */
	public boolean deepInside(int x, int z, double band, double margin) {
		if (x <= minX || x >= maxX || z <= minZ || z >= maxZ) return false;
		return columnDepth(x, z) > band + margin;
	}

	@Override
	public String toString() {
		StringBuilder sb = new StringBuilder("zone ").append(xs.length).append("-gon");
		for (int i = 0; i < xs.length; i++) sb.append(String.format(" (%.0f,%.0f)", xs[i], zs[i]));
		return sb.append(String.format(" area %.1f km2 band %s", area() / 1e6, band > 0 ? String.format("%.0f", band) : "default")).toString();
	}

	private static final class ColumnCache {
		int cx, cz;
		boolean valid;
		final double[] d = new double[256];
	}
}
