package com.yourname.radaraddon.ai.ground.nav;

/**
 * A planned ground route: a polyline already string-pulled and filleted (corner arcs sampled about every metre) with, per vertex, the
 * surface height and the speed cap of the trajectory profile (curvature, grade, grade change, corridor width, braking to the end; see
 * {@link GroundNavSmoother}), and per segment the corridor half-width (minimum clearance to a blocked cell face along it, what a
 * formation may spread into). {@code goal} is where the route ends (snapped to the nearest drivable cell, or the closest reachable
 * point for PARTIAL); {@code asked} is the point requested. Arc-length queries extrapolate beyond both ends along the end segments.
 */
public final class GroundRoute {
	public int status = GroundNavStatus.NO_PATH;
	public double[] x = new double[0], z = new double[0], y = new double[0], s = new double[0], vCap = new double[0], halfWidth = new double[0];
	public double goalX, goalZ, askedX, askedZ;
	/** Planning statistics for the report: fine expansions, abstract expansions, corridor chunks, ticks spent. */
	public long expansions, abstractExpansions;
	public int corridorChunks, planTicks;

	public int n() {
		return x.length;
	}

	public double length() {
		return x.length == 0 ? 0.0 : s[x.length - 1];
	}

	public boolean usable() {
		return x.length >= 2 && (status == GroundNavStatus.FOUND || status == GroundNavStatus.PARTIAL);
	}

	void finishGeometry() {
		int n = x.length;
		s = new double[n];
		for (int i = 1; i < n; i++) s[i] = s[i - 1] + GroundNavMath.hypot(x[i] - x[i - 1], z[i] - z[i - 1]);
		if (halfWidth.length != Math.max(0, n - 1)) halfWidth = new double[Math.max(0, n - 1)];
		if (vCap.length != n) vCap = new double[n];
		if (y.length != n) y = new double[n];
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

	/** Point at arc length sv into out[0..1] (extrapolated beyond the ends). */
	public void pointAt(double sv, double[] out) {
		int n = x.length;
		if (n == 0) {
			out[0] = 0.0;
			out[1] = 0.0;
			return;
		}
		if (n == 1) {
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

	/** Heading of the segment holding arc length sv. */
	public double headingAt(double sv) {
		int n = x.length;
		if (n < 2) return 0.0;
		int i = segmentAt(sv);
		return GroundNavMath.headingOf(x[i + 1] - x[i], z[i + 1] - z[i]);
	}

	/** Speed cap interpolated at arc length sv. */
	public double capAt(double sv) {
		int n = x.length;
		if (n == 0) return 0.0;
		if (n == 1 || sv <= 0.0) return vCap[0];
		if (sv >= s[n - 1]) return vCap[n - 1];
		int i = segmentAt(sv);
		double len = s[i + 1] - s[i];
		double t = len < 1.0e-9 ? 0.0 : (sv - s[i]) / len;
		return vCap[i] + (vCap[i + 1] - vCap[i]) * t;
	}

	/** Corridor half-width of the segment holding arc length sv. */
	public double halfWidthAt(double sv) {
		if (halfWidth.length == 0) return 0.0;
		int i = segmentAt(sv);
		if (i >= halfWidth.length) i = halfWidth.length - 1;
		return halfWidth[i];
	}

	/** Smallest corridor half-width between arc lengths a and b. */
	public double minHalfWidth(double a, double b) {
		if (halfWidth.length == 0) return 0.0;
		int i0 = segmentAt(Math.min(a, b)), i1 = segmentAt(Math.max(a, b));
		double m = Double.POSITIVE_INFINITY;
		for (int i = i0; i <= i1 && i < halfWidth.length; i++) if (halfWidth[i] < m) m = halfWidth[i];
		return m;
	}

	/**
	 * Projects (px, pz) on the segments [segFrom, segTo] (clamped), nearest first by distance, ties to the earlier segment; the window
	 * keeps a route that bends back on itself from being skipped.
	 */
	public void project(double px, double pz, int segFrom, int segTo, GroundNavProjection out) {
		int n = x.length;
		if (n < 2) {
			out.seg = 0;
			out.t = 0.0;
			out.s = 0.0;
			out.x = n == 0 ? px : x[0];
			out.z = n == 0 ? pz : z[0];
			out.distance = n == 0 ? 0.0 : GroundNavMath.hypot(px - x[0], pz - z[0]);
			return;
		}
		if (segFrom < 0) segFrom = 0;
		if (segTo > n - 2) segTo = n - 2;
		if (segFrom > segTo) segFrom = segTo;
		double best = Double.POSITIVE_INFINITY;
		for (int i = segFrom; i <= segTo; i++) {
			double t = GroundNavMath.segmentT(x[i], z[i], x[i + 1], z[i + 1], px, pz);
			double fx = x[i] + (x[i + 1] - x[i]) * t, fz = z[i] + (z[i + 1] - z[i]) * t;
			double d = GroundNavMath.hypot(px - fx, pz - fz);
			if (d < best - 1.0e-9) {
				best = d;
				out.seg = i;
				out.t = t;
				out.x = fx;
				out.z = fz;
				out.s = s[i] + (s[i + 1] - s[i]) * t;
				out.distance = d;
			}
		}
	}
}
