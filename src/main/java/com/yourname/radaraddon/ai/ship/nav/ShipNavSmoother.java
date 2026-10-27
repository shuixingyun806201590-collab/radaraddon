package com.yourname.radaraddon.ai.ship.nav;

/**
 * Turns an A* cell path into a {@link ShipRoute}:
 * <ol>
 * <li>string pulling: greedy line-of-sight shortcuts over the chart (a segment is clear when every sample half a cell apart has point
 * clearance at least the planning clearance), segments capped at 1 km so corridor widths stay local;</li>
 * <li>fillets: every corner sharper than 3 degrees is replaced by a circular arc of the hull's turn radius (tangent points
 * {@code R tan(theta/2)} down each leg, shrunk when a leg is too short). The arc cuts inside the corner by {@code R (sec(theta/2) - 1)},
 * 34 m for a right angle at 83 m, so an arc that would cut into the clearance band pushes the corner outward along the bisector
 * (in 1 cell steps up to 12 cells, legs re-checked) and only if no outward position fits is the arc tightened below the hull's radius
 * (the follower then cuts the corner as well as it can and the guard watches the terrain);</li>
 * <li>corridor half-width per segment: the minimum point clearance along it (what a formation can spread into).</li>
 * </ol>
 * Pending chart cells (-1) count as blocked for shortcuts and arcs, so a route never relies on terrain nobody sampled.
 */
final class ShipNavSmoother {
	private final ShipNavLayer layer;
	private final int reach;
	private final double c, cell, turnRadius;

	ShipNavSmoother(ShipNavLayer layer, int reach, double clearance, double turnRadius) {
		this.layer = layer;
		this.reach = reach;
		this.c = clearance;
		this.cell = layer.map.cell;
		this.turnRadius = turnRadius;
	}

	/** Clearance at a point, or -1 when pending; samples along a segment use this. */
	private double at(double x, double z) {
		return layer.clearAt(x, z, reach);
	}

	/** Minimum point clearance along a-b (samples every half cell), -1 when any sample is pending. */
	double minAlong(double ax, double az, double bx, double bz) {
		double len = ShipNavMath.hypot(bx - ax, bz - az);
		int n = (int) Math.ceil(len / (cell * 0.5));
		if (n < 1) n = 1;
		double m = Double.POSITIVE_INFINITY;
		for (int i = 0; i <= n; i++) {
			double t = (double) i / n;
			double v = at(ax + (bx - ax) * t, az + (bz - az) * t);
			if (v < 0.0) return -1.0;
			if (v < m) m = v;
		}
		return m;
	}

	boolean clear(double ax, double az, double bx, double bz) {
		return minAlong(ax, az, bx, bz) >= c;
	}

	/** Builds the route from cell-centre points p[0..n-1] (already including the exact start / end points). */
	ShipRoute build(double[] px, double[] pz, int n) {
		// 1. string pulling
		double[] qx = new double[n], qz = new double[n];
		int m = 0;
		int i = 0;
		qx[m] = px[0];
		qz[m] = pz[0];
		m++;
		while (i < n - 1) {
			int j = i + 1;
			while (j + 1 < n && ShipNavMath.hypot(px[j + 1] - px[i], pz[j + 1] - pz[i]) <= 1000.0 && clear(px[i], pz[i], px[j + 1], pz[j + 1])) j++;
			qx[m] = px[j];
			qz[m] = pz[j];
			m++;
			i = j;
		}
		// 2. fillets
		double[] ox = new double[m * 24 + 2], oz = new double[m * 24 + 2];
		int k = 0;
		ox[k] = qx[0];
		oz[k] = qz[0];
		k++;
		for (int v = 1; v + 1 < m; v++) {
			// each corner's incoming leg starts at the last point written: the previous arc's exit, or the previous corner itself
			k = fillet(ox[k - 1], oz[k - 1], qx[v], qz[v], qx[v + 1], qz[v + 1], ox, oz, k);
		}
		ox[k] = qx[m - 1];
		oz[k] = qz[m - 1];
		k++;
		ShipRoute r = new ShipRoute();
		r.x = new double[k];
		r.z = new double[k];
		System.arraycopy(ox, 0, r.x, 0, k);
		System.arraycopy(oz, 0, r.z, 0, k);
		r.halfWidth = new double[Math.max(0, k - 1)];
		for (int sgm = 0; sgm + 1 < k; sgm++) {
			double w = minAlong(r.x[sgm], r.z[sgm], r.x[sgm + 1], r.z[sgm + 1]);
			r.halfWidth[sgm] = w < 0.0 ? c : w;
		}
		r.finishGeometry();
		return r;
	}

	/** Appends the corner (prev -> corner -> next) as an arc (or the corner itself) to o[]; returns the new count. */
	private int fillet(double ax, double az, double cx, double cz, double bx, double bz, double[] ox, double[] oz, int k) {
		double h1 = ShipNavMath.headingOf(cx - ax, cz - az), h2 = ShipNavMath.headingOf(bx - cx, bz - cz);
		double turn = ShipNavMath.wrap(h2 - h1);
		double theta = Math.abs(turn);
		if (theta < Math.toRadians(3.0)) {
			ox[k] = cx;
			oz[k] = cz;
			return k + 1;
		}
		double l1 = ShipNavMath.hypot(cx - ax, cz - az), l2 = ShipNavMath.hypot(bx - cx, bz - cz);
		double tanHalf = Math.tan(theta * 0.5);
		double dMax = 0.5 * Math.min(l1, l2);
		double radius = turnRadius;
		double d = radius * tanHalf;
		if (d > dMax) {
			d = dMax;
			radius = d / tanHalf;
		}
		// try the corner where it is, then pushed outward (away from the inside of the turn) one cell at a time
		double ux = Math.sin(h1), uz = Math.cos(h1), vx = Math.sin(h2), vz = Math.cos(h2);
		double bisX = -ux + vx, bisZ = -uz + vz;
		double bl = ShipNavMath.hypot(bisX, bisZ);
		if (bl > 1.0e-9) {
			bisX /= bl;
			bisZ /= bl;
		}
		for (int push = 0; push <= 12; push++) {
			double kx = cx - bisX * push * cell, kz = cz - bisZ * push * cell;
			if (push > 0 && !(clear(ax, az, kx, kz) && clear(kx, kz, bx, bz))) continue;
			double hh1 = ShipNavMath.headingOf(kx - ax, kz - az), hh2 = ShipNavMath.headingOf(bx - kx, bz - kz);
			double th = Math.abs(ShipNavMath.wrap(hh2 - hh1));
			if (th < Math.toRadians(3.0)) {
				ox[k] = kx;
				oz[k] = kz;
				return k + 1;
			}
			double tl1 = ShipNavMath.hypot(kx - ax, kz - az), tl2 = ShipNavMath.hypot(bx - kx, bz - kz);
			double th2 = Math.tan(th * 0.5);
			double dd = radius * th2, dm = 0.5 * Math.min(tl1, tl2), rr = radius;
			if (dd > dm) {
				dd = dm;
				rr = dd / th2;
			}
			int kk = arc(ax, az, kx, kz, bx, bz, hh1, hh2, dd, rr, ox, oz, k, true);
			if (kk > 0) return kk;
		}
		// nothing fits outward: tighten the arc at the original corner until it is clear
		for (int shrink = 0; shrink < 6; shrink++) {
			radius *= 0.7;
			d = radius * tanHalf;
			int kk = arc(ax, az, cx, cz, bx, bz, h1, h2, d, radius, ox, oz, k, true);
			if (kk > 0) return kk;
		}
		return arc(ax, az, cx, cz, bx, bz, h1, h2, d, radius, ox, oz, k, false);
	}

	/** Samples the fillet arc; returns the new count, or 0 when check is set and a sample is not clear. */
	private int arc(double ax, double az, double cx, double cz, double bx, double bz, double h1, double h2, double d, double radius,
			double[] ox, double[] oz, int k, boolean check) {
		double turn = ShipNavMath.wrap(h2 - h1);
		double theta = Math.abs(turn);
		double ux = Math.sin(h1), uz = Math.cos(h1);
		double tx = cx - ux * d, tz = cz - uz * d;
		// centre: perpendicular from the tangent point toward the inside of the turn (port side when turning port = heading increases)
		double sgn = turn > 0.0 ? 1.0 : -1.0;
		double px = Math.cos(h1) * sgn, pz = -Math.sin(h1) * sgn;
		double ccx = tx + px * radius, ccz = tz + pz * radius;
		int steps = (int) Math.ceil(radius * theta / 10.0);
		if (steps < 3) steps = 3;
		if (steps > 20) steps = 20;
		int kk = k;
		for (int i = 0; i <= steps; i++) {
			double h = h1 + turn * i / steps;
			double sx = ccx - Math.cos(h) * sgn * radius, sz = ccz + Math.sin(h) * sgn * radius;
			if (check) {
				double v = at(sx, sz);
				if (v < c) return 0;
			}
			ox[kk] = sx;
			oz[kk] = sz;
			kk++;
		}
		if (check && !(clear(ax, az, ox[k], oz[k]) && clear(ox[kk - 1], oz[kk - 1], bx, bz))) return 0;
		return kk;
	}
}
