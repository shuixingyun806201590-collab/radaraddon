package com.yourname.radaraddon.airc;

/**
 * AIRC: the one geometric kernel, a box cut by a half-space. Volume, first moments and the area of the cut of
 * {@code [0,sx] x [0,sy] x [0,sz]} below a plane, exact to rounding, by inclusion-exclusion over the corner simplices:
 * the corner region {@code x >= 0, a.x <= d} is a simplex of volume {@code d^k / (k! * prod a)} with its centroid at {@code d / ((k+1) a_i)},
 * and the box is that simplex minus the simplices shifted by each extent, plus those shifted by two, minus the one shifted by three.
 * <p>
 * An axis whose slope across the box is under {@link #DEGENERATE} of the whole height span is nearly level: there the closed form,
 * which divides by the slope, would lose about {@code log10(1 / (24 tau^3))} digits in the moments (five stay at the threshold), so the
 * lower-dimensional closed form is integrated along that axis by three Gauss points instead. No dead band: the wedge that rights a
 * hull at a thousandth of a degree is in the answer. Top-level, no state.
 */
public final class AircClip {
	public static final double DEGENERATE = 2.0e-4;
	/** Slots of the result array. */
	public static final int VOL = 0, MX = 1, MY = 2, MZ = 3, AREA = 4, SLOTS = 5;

	private AircClip() {
	}

	/**
	 * The part of the box with {@code a.x <= d}, where a = (ax, ay, az) >= 0 is a unit normal and x is measured from the box's lowest
	 * corner along a (so d is the height of the plane above that corner). out[VOL], out[MX..MZ] = the integral of x, y, z over the part
	 * (from the same corner), out[AREA] = the area of the plane inside the box.
	 */
	public static void low(double sx, double sy, double sz, double ax, double ay, double az, double d, double[] out) {
		double hx = ax * sx, hy = ay * sy, hz = az * sz, span = hx + hy + hz;
		double full = sx * sy * sz;
		if (!(d > 0) || !(full > 0)) {
			out[VOL] = out[MX] = out[MY] = out[MZ] = out[AREA] = 0;
			return;
		}
		if (d >= span) {
			full(sx, sy, sz, full, out);
			return;
		}
		// the commonest cut, a column: the plane crosses only the four edges along one axis (a hull box at the waterline). The height
		// of the cut along that axis is linear over the box's cross-section, so the integrals are closed and need no small divisor
		if (d < hx && d > hy + hz) {
			column(sy, sz, sx, ay, az, ax, d - 0.5 * (hy + hz), hy, hz, out, MY, MZ, MX);
			return;
		}
		if (d < hy && d > hx + hz) {
			column(sx, sz, sy, ax, az, ay, d - 0.5 * (hx + hz), hx, hz, out, MX, MZ, MY);
			return;
		}
		if (d < hz && d > hx + hy) {
			column(sx, sy, sz, ax, ay, az, d - 0.5 * (hx + hy), hx, hy, out, MX, MY, MZ);
			return;
		}
		double thr = DEGENERATE * span;
		boolean actX = hx >= thr, actY = hy >= thr, actZ = hz >= thr;
		if (actX && actY && actZ) {
			simplex3(sx, sy, sz, ax, ay, az, d, out);
		} else {
			// a nearly level axis: integrate the lower-dimensional closed form along it by three Gauss points (the plane's height
			// changes so little across the box that the integrand is a polynomial there, bar a breakpoint inside the sliver)
			double v = 0, mx = 0, my = 0, mz = 0, area = 0;
			int gx = actX ? 1 : 3, gy = actY ? 1 : 3, gz = actZ ? 1 : 3;
			for (int i = 0; i < gx; i++) {
				double px = actX ? 0 : GAUSS_X[i] * sx, wx = actX ? 1 : GAUSS_W[i] * sx;
				for (int j = 0; j < gy; j++) {
					double py = actY ? 0 : GAUSS_X[j] * sy, wy = actY ? 1 : GAUSS_W[j] * sy;
					for (int k = 0; k < gz; k++) {
						double pz = actZ ? 0 : GAUSS_X[k] * sz, wz = actZ ? 1 : GAUSS_W[k] * sz;
						double dd = d - (actX ? 0 : ax * px) - (actY ? 0 : ay * py) - (actZ ? 0 : az * pz);
						if (!(dd > 0)) continue;
						double w = wx * wy * wz;
						// the active axes only: sizes of the others are in the weight
						double a0, s0, a1 = 0, s1 = 0;
						int n;
						if (actX) {
							a0 = ax;
							s0 = sx;
							n = 1;
							if (actY) {
								a1 = ay;
								s1 = sy;
								n = 2;
							} else if (actZ) {
								a1 = az;
								s1 = sz;
								n = 2;
							}
						} else if (actY) {
							a0 = ay;
							s0 = sy;
							n = 1;
							if (actZ) {
								a1 = az;
								s1 = sz;
								n = 2;
							}
						} else {
							a0 = az;
							s0 = sz;
							n = 1;
						}
						double pv, pm0, pm1 = 0, pa;
						if (n == 1) {
							double len = Math.min(dd / a0, s0);
							pv = len;
							pm0 = 0.5 * len * len;
							pa = dd < a0 * s0 ? 1 / a0 : 0;
						} else {
							double h0 = a0 * s0, h1 = a1 * s1, inv = 1 / (2 * a0 * a1), invA = 1 / (a0 * a1), c0 = 1 / (3 * a0), c1 = 1 / (3 * a1);
							pv = pm0 = pa = 0;
							for (int mask = 0; mask < 4; mask++) {
								double ds = dd - ((mask & 1) != 0 ? h0 : 0) - ((mask & 2) != 0 ? h1 : 0);
								if (!(ds > 0)) continue;
								double sign = (mask == 1 || mask == 2) ? -1 : 1;
								double t = sign * ds * ds * inv;
								pv += t;
								pm0 += t * (((mask & 1) != 0 ? s0 : 0) + ds * c0);
								pm1 += t * (((mask & 2) != 0 ? s1 : 0) + ds * c1);
								pa += sign * ds * invA;
							}
						}
						v += w * pv;
						area += w * pa;
						// the first active axis is x if x is active, else y, else z; the second is the next active one
						if (actX) {
							mx += w * pm0;
							if (actY) my += w * pm1;
							else my += w * py * pv;
							if (actZ) mz += w * (actY ? 0 : pm1);
							else mz += w * pz * pv;
						} else {
							mx += w * px * pv;
							if (actY) {
								my += w * pm0;
								if (actZ) mz += w * pm1;
								else mz += w * pz * pv;
							} else {
								my += w * py * pv;
								mz += w * pm0;
							}
						}
					}
				}
			}
			out[VOL] = v;
			out[MX] = mx;
			out[MY] = my;
			out[MZ] = mz;
			out[AREA] = area;
		}
		if (out[VOL] < 0) out[VOL] = 0;
		if (out[VOL] > full) out[VOL] = full;
		if (out[AREA] < 0) out[AREA] = 0;
	}

	/**
	 * A column along the main axis m (slope am), cross-section sj x sl with slopes aj, al (hj = aj * sj, hl = al * sl): its cut height
	 * is {@code (c - aj (xj - sj/2) - al (xl - sl/2)) / am}, c = the plane's height over the middle of the cross-section.
	 */
	private static void column(double sj, double sl, double sm, double aj, double al, double am, double c, double hj, double hl, double[] out, int slotJ, int slotL,
			int slotM) {
		double cross = sj * sl, v = cross * c / am;
		out[VOL] = v;
		out[AREA] = cross / am;
		out[slotM] = cross * (c * c + (hj * hj + hl * hl) / 12) / (2 * am * am);
		out[slotJ] = 0.5 * sj * v - aj * sj * sj * cross / (12 * am);
		out[slotL] = 0.5 * sl * v - al * sl * sl * cross / (12 * am);
	}

	/** Three-point Gauss-Legendre on [0, 1]. */
	private static final double[] GAUSS_X = {0.5 - 0.5 * Math.sqrt(0.6), 0.5, 0.5 + 0.5 * Math.sqrt(0.6)};
	private static final double[] GAUSS_W = {5.0 / 18.0, 8.0 / 18.0, 5.0 / 18.0};

	/** All three axes sloped: the eight corner simplices. */
	private static void simplex3(double sx, double sy, double sz, double ax, double ay, double az, double d, double[] out) {
		double h0 = ax * sx, h1 = ay * sy, h2 = az * sz;
		double inv = 1 / (6 * ax * ay * az), invA = 1 / (2 * ax * ay * az), c0 = 1 / (4 * ax), c1 = 1 / (4 * ay), c2 = 1 / (4 * az);
		double vol = 0, m0 = 0, m1 = 0, m2 = 0, area = 0;
		for (int mask = 0; mask < 8; mask++) {
			double ds = d - ((mask & 1) != 0 ? h0 : 0) - ((mask & 2) != 0 ? h1 : 0) - ((mask & 4) != 0 ? h2 : 0);
			if (!(ds > 0)) continue;
			double sign = (Integer.bitCount(mask) & 1) != 0 ? -1 : 1;
			double t = sign * ds * ds * ds * inv;
			vol += t;
			m0 += t * (((mask & 1) != 0 ? sx : 0) + ds * c0);
			m1 += t * (((mask & 2) != 0 ? sy : 0) + ds * c1);
			m2 += t * (((mask & 4) != 0 ? sz : 0) + ds * c2);
			area += sign * ds * ds * invA;
		}
		out[VOL] = vol;
		out[MX] = m0;
		out[MY] = m1;
		out[MZ] = m2;
		out[AREA] = area;
	}

	private static void full(double sx, double sy, double sz, double full, double[] out) {
		out[VOL] = full;
		out[MX] = 0.5 * sx * full;
		out[MY] = 0.5 * sy * full;
		out[MZ] = 0.5 * sz * full;
		out[AREA] = 0;
	}

	/**
	 * The same for a signed unit normal n and moments from the box's minimum corner: the part of the box with {@code n.x <= (the plane d
	 * above the box's lowest corner along n)}. A negative component mirrors that axis.
	 */
	public static void signed(double sx, double sy, double sz, double nx, double ny, double nz, double d, double[] out) {
		low(sx, sy, sz, Math.abs(nx), Math.abs(ny), Math.abs(nz), d, out);
		double v = out[VOL];
		if (nx < 0) out[MX] = sx * v - out[MX];
		if (ny < 0) out[MY] = sy * v - out[MY];
		if (nz < 0) out[MZ] = sz * v - out[MZ];
	}

	/** The height span of the box along the normal: at {@code d >= span} the whole box is below the plane. */
	public static double span(double sx, double sy, double sz, double nx, double ny, double nz) {
		return Math.abs(nx) * sx + Math.abs(ny) * sy + Math.abs(nz) * sz;
	}

	/**
	 * The plane height d (above the lowest corner) under which the box holds {@code volume}: Newton on the monotone volume with the cut's
	 * area as its slope, kept inside a bisection bracket. {@code guess} (the last answer, or NaN) starts it. scratch needs SLOTS.
	 */
	public static double level(double sx, double sy, double sz, double nx, double ny, double nz, double volume, double guess, double[] scratch) {
		double ax = Math.abs(nx), ay = Math.abs(ny), az = Math.abs(nz);
		double span = ax * sx + ay * sy + az * sz, full = sx * sy * sz;
		if (!(volume > 0)) return 0;
		if (volume >= full) return span;
		double lo = 0, hi = span, tol = 1.0e-10 * full;
		double d = guess > 0 && guess < span ? guess : span * (volume / full);
		for (int it = 0; it < 80; it++) {
			low(sx, sy, sz, ax, ay, az, d, scratch);
			double f = scratch[VOL] - volume;
			if (Math.abs(f) <= tol) return d;
			if (f > 0) hi = d;
			else lo = d;
			if (hi - lo <= 1.0e-14 * span) break;
			double area = scratch[AREA];
			double nd = area > 0 ? d - f / area : Double.NaN;
			d = nd > lo && nd < hi ? nd : 0.5 * (lo + hi);
		}
		return 0.5 * (lo + hi);
	}
}
