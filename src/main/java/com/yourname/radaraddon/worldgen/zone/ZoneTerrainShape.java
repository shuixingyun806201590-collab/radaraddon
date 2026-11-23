package com.yourname.radaraddon.worldgen.zone;

/**
 * TERR-0: the triangle whose terrain is swapped, immutable (read on world-gen threads without locks).
 * <p>Weight t: 0 outside the triangle and on its edges, 1 deeper inside than the band, smoothstep in between; the band lies
 * inside the triangle so the ground outside it is exactly vanilla. The depth of a point inside a convex polygon is its
 * distance to the nearest edge line; outside, the most negative edge-line distance is used, which is never farther than the
 * true distance (gates built on it open a little early, never late).
 */
public final class ZoneTerrainShape {
	public static final double DEFAULT_BAND = 128.0;
	/** How far one density array can reach from its first point (vanilla: a cell or a column; 2 chunks of slack). */
	public static final double ARRAY_REACH = 32.0;

	private final double ax, az, bx, bz, cx, cz;
	/** Inward unit normals of the three edges (a-b, b-c, c-a) after making the order counter-clockwise. */
	private final double nabX, nabZ, nbcX, nbcZ, ncaX, ncaZ;
	private final double minX, maxX, minZ, maxZ;
	/** Band from the world's zone file, or NaN when the file leaves it to the density function. */
	private final double band;

	public ZoneTerrainShape(double ax, double az, double bx, double bz, double cx, double cz, double band) {
		double cross = (bx - ax) * (cz - az) - (bz - az) * (cx - ax);
		if (Math.abs(cross) < 1.0) throw new IllegalArgumentException("degenerate zone triangle");
		if (cross < 0) { double tx = bx, tz = bz; bx = cx; bz = cz; cx = tx; cz = tz; }
		this.ax = ax; this.az = az; this.bx = bx; this.bz = bz; this.cx = cx; this.cz = cz;
		double[] n = inward(ax, az, bx, bz); nabX = n[0]; nabZ = n[1];
		n = inward(bx, bz, cx, cz); nbcX = n[0]; nbcZ = n[1];
		n = inward(cx, cz, ax, az); ncaX = n[0]; ncaZ = n[1];
		minX = Math.min(ax, Math.min(bx, cx)); maxX = Math.max(ax, Math.max(bx, cx));
		minZ = Math.min(az, Math.min(bz, cz)); maxZ = Math.max(az, Math.max(bz, cz));
		this.band = band;
	}

	/** Inward normal of edge p-q for a counter-clockwise triangle (x right, z down as in the world: "left" of p->q). */
	private static double[] inward(double px, double pz, double qx, double qz) {
		double dx = qx - px, dz = qz - pz, len = Math.sqrt(dx * dx + dz * dz);
		return new double[]{-dz / len, dx / len};
	}

	/** Signed depth: distance to the nearest edge line inside (positive), a lower bound of the distance outside (negative). */
	public double depth(double x, double z) {
		double d1 = (x - ax) * nabX + (z - az) * nabZ;
		double d2 = (x - bx) * nbcX + (z - bz) * nbcZ;
		double d3 = (x - cx) * ncaX + (z - cz) * ncaZ;
		return Math.min(d1, Math.min(d2, d3));
	}

	/** The band to use: the zone file's when it has one, else the density function's. */
	public double band(double fallback) {
		return band > 0 ? band : fallback;
	}

	/** Weight t in [0, 1]; exactly 0 outside the triangle (cheap box reject first). */
	public double weight(double x, double z, double band) {
		if (x <= minX || x >= maxX || z <= minZ || z >= maxZ) return 0.0;
		double d = depth(x, z);
		if (d <= 0.0) return 0.0;
		if (d >= band) return 1.0;
		double s = d / band;
		return s * s * (3.0 - 2.0 * s);
	}

	/** True when (x, z) is outside the triangle by more than {@code margin} (inner terrain never needed there). */
	public boolean farOutside(double x, double z, double margin) {
		if (x < minX - margin || x > maxX + margin || z < minZ - margin || z > maxZ + margin) return true;
		return depth(x, z) < -margin;
	}

	/** True when (x, z) is deeper inside than band + margin (outer terrain never needed there). */
	public boolean deepInside(double x, double z, double band, double margin) {
		if (x <= minX || x >= maxX || z <= minZ || z >= maxZ) return false;
		return depth(x, z) > band + margin;
	}

	@Override
	public String toString() {
		return String.format("zone (%.0f,%.0f) (%.0f,%.0f) (%.0f,%.0f) band %s", ax, az, bx, bz, cx, cz,
				band > 0 ? String.format("%.0f", band) : "default");
	}
}
