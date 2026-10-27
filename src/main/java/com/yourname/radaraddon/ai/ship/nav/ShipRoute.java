package com.yourname.radaraddon.ai.ship.nav;

/**
 * A planned route (card section 3.3): a polyline of waypoints already string-pulled and filleted with the hull's turn radius (corner arcs
 * are sampled every ~10 m), with per segment the corridor half-width the chart guarantees (the minimum point clearance along the
 * segment), per vertex the signed curvature (positive = heading increases = port turn), and the {@link ShipNavStatus}. {@code goal} is
 * where the route ends (moved to the nearest navigable water when the asked point was on land, or the closest reachable point for
 * PARTIAL); {@code asked} is the point requested.
 * <p>Arc-length queries extrapolate beyond both ends along the end segments so formation slots behind the flagship at the start are
 * well defined.
 */
public final class ShipRoute {
	public ShipNavStatus status = ShipNavStatus.NO_PATH;
	public double[] x = new double[0], z = new double[0], s = new double[0], halfWidth = new double[0], curvature = new double[0];
	public double goalX, goalZ, askedX, askedZ, clearance;
	/** Cells expanded and terrain samples taken while planning, for the report. */
	public long expansions;

	public ShipRoute() {
	}

	public int n() {
		return x.length;
	}

	public double length() {
		return x.length == 0 ? 0.0 : s[x.length - 1];
	}

	public boolean usable() {
		return x.length >= 2 && (status == ShipNavStatus.FOUND || status == ShipNavStatus.PARTIAL);
	}

	void finishGeometry() {
		int n = x.length;
		s = new double[n];
		for (int i = 1; i < n; i++) s[i] = s[i - 1] + ShipNavMath.hypot(x[i] - x[i - 1], z[i] - z[i - 1]);
		curvature = new double[n];
		for (int i = 1; i + 1 < n; i++) {
			double h0 = ShipNavMath.headingOf(x[i] - x[i - 1], z[i] - z[i - 1]), h1 = ShipNavMath.headingOf(x[i + 1] - x[i], z[i + 1] - z[i]);
			double len = 0.5 * ((s[i] - s[i - 1]) + (s[i + 1] - s[i]));
			curvature[i] = len < 1.0e-6 ? 0.0 : ShipNavMath.wrap(h1 - h0) / len;
		}
		if (halfWidth.length != Math.max(0, n - 1)) halfWidth = new double[Math.max(0, n - 1)];
	}

	/** Segment index holding arc length sv (clamped to the ends). */
	public int segmentAt(double sv) {
		int n = x.length;
		if (n < 2) return 0;
		if (sv <= 0.0) return 0;
		if (sv >= s[n - 1]) return n - 2;
		int lo = 0, hi = n - 2;
		while (lo < hi) {
			int mid = (lo + hi + 1) >> 1;
			if (s[mid] <= sv) lo = mid;
			else hi = mid - 1;
		}
		return lo;
	}

	/** Heading of the segment at arc length sv. */
	public double headingAt(double sv) {
		if (x.length < 2) return 0.0;
		int i = segmentAt(sv);
		return ShipNavMath.headingOf(x[i + 1] - x[i], z[i + 1] - z[i]);
	}

	/** Position at arc length sv (extrapolated beyond the ends); out[0] = x, out[1] = z. */
	public void pointAt(double sv, double[] out) {
		if (x.length == 0) {
			out[0] = 0.0;
			out[1] = 0.0;
			return;
		}
		if (x.length == 1) {
			out[0] = x[0];
			out[1] = z[0];
			return;
		}
		int i = segmentAt(sv);
		double len = s[i + 1] - s[i];
		double t = len < 1.0e-9 ? 0.0 : (sv - s[i]) / len;
		out[0] = x[i] + (x[i + 1] - x[i]) * t;
		out[1] = z[i] + (z[i + 1] - z[i]) * t;
	}

	/** Signed curvature near arc length sv (the larger magnitude of the two vertices of its segment). */
	public double curvatureAt(double sv) {
		if (x.length < 3) return 0.0;
		int i = segmentAt(sv);
		double a = curvature[i], b = curvature[i + 1];
		return Math.abs(a) > Math.abs(b) ? a : b;
	}

	/** Corridor half-width of the segment at sv. */
	public double halfWidthAt(double sv) {
		if (halfWidth.length == 0) return 0.0;
		return halfWidth[segmentAt(sv)];
	}

	/** Smallest corridor half-width over arc lengths [s0, s1] (clamped to the route). */
	public double minHalfWidth(double s0, double s1) {
		if (halfWidth.length == 0) return 0.0;
		int a = segmentAt(s0), b = segmentAt(s1);
		double m = Double.POSITIVE_INFINITY;
		for (int i = a; i <= b; i++) if (halfWidth[i] < m) m = halfWidth[i];
		return m;
	}

	/** Largest unsigned curvature over arc lengths [s0, s1]. */
	public double maxCurvature(double s0, double s1) {
		if (x.length < 3) return 0.0;
		int a = segmentAt(s0), b = segmentAt(s1);
		double m = 0.0;
		for (int i = a; i <= b + 1 && i < x.length; i++) if (Math.abs(curvature[i]) > m) m = Math.abs(curvature[i]);
		return m;
	}

	/**
	 * Nearest route point to (px, pz) among segments [segFrom, segTo] (clamped); the window keeps a follower from jumping to a later
	 * part of a route that bends back on itself.
	 */
	public void project(double px, double pz, int segFrom, int segTo, ShipNavProjection out) {
		int n = x.length;
		if (n < 2) {
			out.seg = 0;
			out.t = 0.0;
			out.s = 0.0;
			out.x = n == 1 ? x[0] : px;
			out.z = n == 1 ? z[0] : pz;
			out.heading = 0.0;
			out.lateral = 0.0;
			out.distance = ShipNavMath.hypot(px - out.x, pz - out.z);
			return;
		}
		if (segFrom < 0) segFrom = 0;
		if (segTo > n - 2) segTo = n - 2;
		if (segFrom > segTo) segFrom = segTo;
		double best = Double.POSITIVE_INFINITY;
		for (int i = segFrom; i <= segTo; i++) {
			double t = ShipNavMath.segmentT(x[i], z[i], x[i + 1], z[i + 1], px, pz);
			double qx = x[i] + (x[i + 1] - x[i]) * t, qz = z[i] + (z[i + 1] - z[i]) * t;
			double d = ShipNavMath.hypot(px - qx, pz - qz);
			if (d < best - 1.0e-9) {
				best = d;
				out.seg = i;
				out.t = t;
				out.x = qx;
				out.z = qz;
			}
		}
		int i = out.seg;
		out.s = s[i] + (s[i + 1] - s[i]) * out.t;
		out.heading = ShipNavMath.headingOf(x[i + 1] - x[i], z[i + 1] - z[i]);
		out.lateral = ShipNavMath.side(out.heading, px - out.x, pz - out.z);
		out.distance = best;
	}
}
