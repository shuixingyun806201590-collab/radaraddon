package com.yourname.radaraddon.refuel;

/**
 * AR-1 (PL-017, user 11-13 "这个东西还需要一定的物理效果 比如说根据速度 无速度就垂直"): the refuelling hose's shape from
 * gravity and drag alone - no simulation, nothing accumulates. Pure; every vector is {@code double[3]} in the tanker's own
 * (shipyard) frame, blocks = metres, seconds; the caller turns world quantities into that frame through VsPhysics
 * (TK-015 rule 1: what is drawn from a ship block is resolved against that ship every frame).
 * <ul>
 * <li>Loads: gravity along {@code g} (unit, "world down" seen from the tanker); drag along {@code -v}, growing with v^2
 * ({@code v} = the tanker's airspeed at the hose exit, no wind): {@code d = -v|v|}, its part along {@code -g} capped at
 * {@link #UP_MAX} so a dive or a fall never leaves any point of the hose without a downward pull (no fold, the hose
 * still hangs below).</li>
 * <li>Drogue load {@code A = WD g + (WD / V45D^2) d}; each block of hose {@code B = WH g + (WH / V45H^2) d}. At
 * {@code s} blocks above the drogue the hose runs along everything hanging below it: {@code normalize(A + B s)};
 * integrated down from the exit in {@link #SEGMENTS} equal steps. No speed: straight down. Level flight, 20 blocks:
 * the drogue hangs 20 blocks below at 0 m/s, 16.7 at 25, 10.3 at 40, 5.1 at 60 (the KC-130 photos), 1.7 at 105.</li>
 * </ul>
 * Top-level class; no game classes.
 */
public final class HoseShape {
	private HoseShape() {}

	/** Drogue weight, hose weight per block (20 blocks weigh 1.2 drogues). */
	public static final double WD = 1.0, WH = 0.06;
	/** Speeds (m/s) at which the drogue's / a block of hose's drag equals its weight. */
	public static final double V45D = 28.0, V45H = 40.0;
	/** The most drag along {@code -g} (upwards): 0.8 of the drogue's weight-equivalent, so the net load always points down. */
	public static final double UP_MAX = 0.8 * V45D * V45D;
	public static final int SEGMENTS = 24;
	/** The full hose (blocks). */
	public static final double L_MAX = 20.0;

	/** The drag vector {@code -v|v|}, its upward part (along {@code -g}) capped at {@link #UP_MAX}. */
	public static double[] drag(double[] v, double[] g) {
		double sp = len(v);
		double[] d = {-v[0] * sp, -v[1] * sp, -v[2] * sp};
		double up = -dot(d, g);
		if (up > UP_MAX) {
			double k = up - UP_MAX;
			d[0] += k * g[0];
			d[1] += k * g[1];
			d[2] += k * g[2];
		}
		return d;
	}

	/** The free-hanging hose: {@link #SEGMENTS} + 1 points from {@code exit}, each step {@code len / SEGMENTS} long. */
	public static double[][] free(double[] exit, double[] v, double[] g, double len) {
		double[][] p = new double[SEGMENTS + 1][];
		p[0] = exit.clone();
		if (!(len > 1.0E-6)) {
			for (int i = 1; i <= SEGMENTS; i++) {
				p[i] = exit.clone();
			}
			return p;
		}
		double[] d = drag(v, g);
		double kd = WD / (V45D * V45D), kh = WH / (V45H * V45H);
		double[] a = {WD * g[0] + kd * d[0], WD * g[1] + kd * d[1], WD * g[2] + kd * d[2]};
		double[] b = {WH * g[0] + kh * d[0], WH * g[1] + kh * d[1], WH * g[2] + kh * d[2]};
		double step = len / SEGMENTS;
		for (int i = 0; i < SEGMENTS; i++) {
			double s = len - (i + 0.5) * step;
			double[] c = {a[0] + b[0] * s, a[1] + b[1] * s, a[2] + b[2] * s};
			double m = len(c);
			if (!(m > 1.0E-9)) {
				c = g;
				m = len(g);
				if (!(m > 1.0E-9)) {
					c = new double[] {0.0, -1.0, 0.0};
					m = 1.0;
				}
			}
			double k = step / m;
			p[i + 1] = new double[] {p[i][0] + c[0] * k, p[i][1] + c[1] * k, p[i][2] + c[2] * k};
		}
		return p;
	}

	/**
	 * The hose on a receiver's probe: the free shape of {@code len}, sheared linearly so it starts exactly at the exit and
	 * ends exactly at {@code tip}, keeping the same sag along the way.
	 */
	public static double[][] attached(double[] exit, double[] tip, double[] v, double[] g, double len) {
		double[][] p = free(exit, v, g, len);
		double[] off = sub(tip, p[SEGMENTS]);
		for (int i = 1; i < SEGMENTS; i++) {
			double k = (double) i / SEGMENTS;
			p[i] = new double[] {p[i][0] + off[0] * k, p[i][1] + off[1] * k, p[i][2] + off[2] * k};
		}
		p[SEGMENTS] = tip.clone();
		return p;
	}

	/** Which way the drogue's mouth opens: the last step's direction (away from the pod); {@code g} when there is no hose. */
	public static double[] axis(double[][] pts, double[] g) {
		double[] e = sub(pts[pts.length - 1], pts[pts.length - 2]);
		double m = len(e);
		if (!(m > 1.0E-9)) {
			double mg = len(g);
			return mg > 1.0E-9 ? scale(g, 1.0 / mg) : new double[] {0.0, -1.0, 0.0};
		}
		return scale(e, 1.0 / m);
	}

	/** Straight-line distance from the first point to the last. */
	public static double chord(double[][] pts) {
		return len(sub(pts[pts.length - 1], pts[0]));
	}

	/**
	 * The hose lying where it meets the ground (world frame, after the caller resolves the points): up to the arc length
	 * where it first dips under {@code floorY + radius} it is unchanged, the touch point is added, and the rest is laid
	 * flat along {@code horiz} (made horizontal and unit here) at that height - the arc length stays the same, no points
	 * pile up. {@code horiz} of no length: the points come back unchanged.
	 */
	public static double[][] floor(double[][] worldPts, double floorY, double radius, double[] horiz) {
		double top = floorY + radius;
		double[] h = {horiz[0], 0.0, horiz[2]};
		double hm = len(h);
		int n = worldPts.length;
		int k = -1;
		for (int i = 0; i < n; i++) {
			if (worldPts[i][1] < top) {
				k = i;
				break;
			}
		}
		if (!(hm > 1.0E-9) || k < 0) {
			double[][] same = new double[n][];
			for (int i = 0; i < n; i++) {
				same[i] = worldPts[i].clone();
			}
			return same;
		}
		h = scale(h, 1.0 / hm);
		double[] arc = new double[n];
		for (int i = 1; i < n; i++) {
			arc[i] = arc[i - 1] + len(sub(worldPts[i], worldPts[i - 1]));
		}
		double[] touch;
		double sStar;
		if (k == 0) {
			touch = new double[] {worldPts[0][0], top, worldPts[0][2]};
			sStar = 0.0;
		} else {
			double[] a = worldPts[k - 1], b = worldPts[k];
			double t = (a[1] - top) / (a[1] - b[1]);
			touch = new double[] {a[0] + (b[0] - a[0]) * t, top, a[2] + (b[2] - a[2]) * t};
			sStar = arc[k - 1] + (arc[k] - arc[k - 1]) * t;
		}
		// the touch point is its own point unless it sits on the last point above or on the first laid one
		boolean addTouch = k > 0 && len(sub(touch, worldPts[k - 1])) > 1.0E-9 && arc[k] - sStar > 1.0E-9;
		double[][] out = new double[n + (addTouch ? 1 : 0)][];
		int o = 0;
		for (int i = 0; i < k; i++) {
			out[o++] = worldPts[i].clone();
		}
		if (addTouch) {
			out[o++] = touch;
		}
		for (int i = k; i < n; i++) {
			double run = arc[i] - sStar;
			out[o++] = new double[] {touch[0] + h[0] * run, top, touch[2] + h[2] * run};
		}
		return out;
	}

	/** The drogue (the last point) is on the ground: no docking. */
	public static boolean grounded(double[][] worldPts, double floorY, double radius) {
		return worldPts[worldPts.length - 1][1] <= floorY + radius;
	}

	static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	static double len(double[] a) {
		return Math.sqrt(dot(a, a));
	}

	static double[] sub(double[] a, double[] b) {
		return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	static double[] scale(double[] a, double k) {
		return new double[] {a[0] * k, a[1] * k, a[2] * k};
	}

	static double[] cross(double[] a, double[] b) {
		return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	/** The angle between two vectors (rad); pi when either has no length. */
	static double angle(double[] a, double[] b) {
		double m = len(a) * len(b);
		if (!(m > 1.0E-12)) {
			return Math.PI;
		}
		return Math.acos(Math.max(-1.0, Math.min(1.0, dot(a, b) / m)));
	}

	static boolean finite(double[] a) {
		return a != null && Double.isFinite(a[0]) && Double.isFinite(a[1]) && Double.isFinite(a[2]);
	}
}
