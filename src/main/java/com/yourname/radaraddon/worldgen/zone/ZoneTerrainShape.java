package com.yourname.radaraddon.worldgen.zone;

import java.util.Arrays;

/**
 * TERR-0/1: the zone whose terrain is swapped, an immutable simple polygon (any shape, not only a triangle; user 11-23
 * "不一定是必须是3角形 不规则也行"). Read on world-gen threads without locks.
 * <p>Depth = exact signed distance to the boundary (positive inside); {@link ZoneBlendFunction} turns it into its ramps.
 * The noise chunk asks for the same column many times, so depth is cached per thread for the current 16x16 column grid
 * (thread-confined, nothing shared is written; 12 edges x 256 columns per chunk instead of a precomputed table).
 */
public final class ZoneTerrainShape {
	/** Farther than this from the polygon nothing of the zone is ever used: depth is reported as -FAR without computing. */
	public static final double FAR = 2048.0;
	/** How far one density array can reach from its first point (vanilla: a cell or a column; 2 chunks of slack). */
	public static final double ARRAY_REACH = 32.0;

	private final double[] xs, zs;
	private final double minX, maxX, minZ, maxZ;
	private final ThreadLocal<ColumnCache> cache = ThreadLocal.withInitial(ColumnCache::new);

	public ZoneTerrainShape(double[] xs, double[] zs) {
		if (xs.length != zs.length || xs.length < 3) throw new IllegalArgumentException("zone needs 3+ points");
		double area = 0;
		for (int i = 0, j = xs.length - 1; i < xs.length; j = i++) area += xs[j] * zs[i] - xs[i] * zs[j];
		if (Math.abs(area) < 2.0) throw new IllegalArgumentException("degenerate zone polygon");
		this.xs = xs.clone();
		this.zs = zs.clone();
		minX = Arrays.stream(xs).min().getAsDouble(); maxX = Arrays.stream(xs).max().getAsDouble();
		minZ = Arrays.stream(zs).min().getAsDouble(); maxZ = Arrays.stream(zs).max().getAsDouble();
	}

	/** Triangle convenience (TERR-0 tests). */
	public ZoneTerrainShape(double ax, double az, double bx, double bz, double cx, double cz) {
		this(new double[]{ax, bx, cx}, new double[]{az, bz, cz});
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

	/** Depth of a block column (clamped to -FAR far away), cached per thread for the 16x16 column grid last asked about. */
	public double columnDepth(int x, int z) {
		if (x < minX - FAR || x > maxX + FAR || z < minZ - FAR || z > maxZ + FAR) return -FAR;
		ColumnCache c = cache.get();
		int cx = x >> 4, cz = z >> 4;
		if (cx != c.cx || cz != c.cz || !c.valid) { c.cx = cx; c.cz = cz; c.valid = true; Arrays.fill(c.d, Double.NaN); }
		int i = ((x & 15) << 4) | (z & 15);
		double d = c.d[i];
		if (Double.isNaN(d)) c.d[i] = d = Math.max(-FAR, depth(x, z));
		return d;
	}

	@Override
	public String toString() {
		StringBuilder sb = new StringBuilder("zone ").append(xs.length).append("-gon");
		for (int i = 0; i < xs.length; i++) sb.append(String.format(" (%.0f,%.0f)", xs[i], zs[i]));
		return sb.append(String.format(" area %.1f km2", area() / 1e6)).toString();
	}

	private static final class ColumnCache {
		int cx, cz;
		boolean valid;
		final double[] d = new double[256];
	}
}
