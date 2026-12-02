package com.yourname.radaraddon.client.vapor;

import java.util.concurrent.Callable;

/** VAPOR-3D: the worker-thread task: field + iso-shells from a wing snapshot. Pure inputs only (no game objects). */
public final class VaporAeroJob implements Callable<VaporAeroResult> {
	static final float[] ISO = {.08f, .3f, .6f};
	static final int MAX_TRIANGLES = 40000;
	private final VaporWing wing;
	private final double speed, load;
	private final double[] ex, ey, ez;
	private final long mainKey;
	private final int mainVersion;
	private final boolean buildShells;

	public VaporAeroJob(VaporWing wing, double speed, double load, double[] ex, double[] ey, double[] ez, long mainKey, int mainVersion) {
		this(wing, speed, load, ex, ey, ez, mainKey, mainVersion, true);
	}

	/** Only the explicit iso-shell mesh mode needs marching tetrahedra; volume, slices and continuous cloud do not. */
	public VaporAeroJob(VaporWing wing, double speed, double load, double[] ex, double[] ey, double[] ez, long mainKey,
			int mainVersion, boolean buildShells) {
		this.wing = wing;
		this.speed = speed;
		this.load = load;
		this.ex = ex;
		this.ey = ey;
		this.ez = ez;
		this.mainKey = mainKey;
		this.mainVersion = mainVersion;
		this.buildShells = buildShells;
	}

	/**
	 * VAPOR-P emission volume (user 11-24, the F-15E photo: "非得是线或者长方形吗……整个机体后半部分都是凝结云"). Emitting from the
	 * model's coldest cells gave two streaks behind the wing roots; the photo shows one continuous cloud over the whole rear half
	 * of the aircraft, tip to tip and over the fuselage, starting some way behind the leading edge, thin over the wing (the wing
	 * shows through) and thicker and denser aft, its back edge a smooth arc that reaches past the tail on the centreline and closes
	 * in at the tips. So the model now decides only whether and how strongly the air condenses ({@link #strength}, from how far its
	 * coldest air is past the dew point, which follows load factor and speed); the shape is that envelope built on the wing strips
	 * (the fuselage gap bridged), and it grows with the strength: more span covered, the front nearer the leading edge, longer and
	 * thicker aft. Points on a lattice, weighted, at most {@link #MAX_EMIT} (every k-th when there are more); all ride with the
	 * aircraft.
	 */
	static void emission(VaporField f, VaporAeroResult r, VaporWing w) {
		double st = strength(f);
		r.strength = (float) st;
		if (st <= .01 || w.count == 0) return;
		Integer[] order = new Integer[w.count];
		for (int i = 0; i < w.count; i++) order[i] = i;
		java.util.Arrays.sort(order, (p, q) -> Double.compare(w.z[p], w.z[q]));
		double zLo = Double.MAX_VALUE, zHi = -Double.MAX_VALUE, root = 0;
		for (int i = 0; i < w.count; i++) {
			zLo = Math.min(zLo, w.z[i] - w.halfWidth[i]);
			zHi = Math.max(zHi, w.z[i] + w.halfWidth[i]);
			root = Math.max(root, w.chord(i));
		}
		double half = Math.max(.5, (zHi - zLo) * .5), zc = (zLo + zHi) * .5;
		double hs = Math.max(.3, Math.max(half * 2, root) / 40);
		double cover = .45 + .55 * st, front = .3 - .2 * st, aft = (.2 + .6 * st) * root, thick = (.5 + .5 * st) * root;
		float[] pts = new float[4096 * 3], wts = new float[4096];
		int n = 0;
		double[] at = new double[3];
		for (double z = zLo + hs * .5; z < zHi; z += hs) {
			double u = Math.abs(z - zc) / half;
			double ws = smooth((cover + .12 - u) / .3) * Math.pow(Math.max(0, 1 - u * u), .25);
			if (ws < .02 || !section(w, order, z, at)) continue;
			double le = at[0], te = at[1], top = at[2], c = le - te;
			double xf = le - front * c, xb = te - aft * Math.sqrt(Math.max(0, 1 - u * u));
			if (xf - xb < hs) continue;
			for (double x = xf; x > xb; x -= hs) {
				double t = (xf - x) / (xf - xb);
				double wx = smooth(t / .2) * (x >= te ? 1 : Math.pow(Math.max(0, 1 - (te - x) / Math.max(1e-6, te - xb)), 1.3));
				double hgt = (.06 + .3 * t) * thick;
				for (double y = 0; y < hgt; y += hs) {
					double wt = ws * wx * (1 - .7 * y / hgt) * (.45 + .55 * t);
					if (wt < .02) continue;
					if (n == wts.length) {
						pts = java.util.Arrays.copyOf(pts, pts.length * 2);
						wts = java.util.Arrays.copyOf(wts, wts.length * 2);
					}
					pts[n * 3] = (float) x;
					pts[n * 3 + 1] = (float) (top + .15 + y);
					pts[n * 3 + 2] = (float) z;
					wts[n++] = (float) wt;
				}
			}
		}
		int step = Math.max(1, (n + MAX_EMIT - 1) / MAX_EMIT), m = (n + step - 1) / step;
		float[] p = new float[m * 3], cum = new float[m];
		boolean[] over = new boolean[m];
		float sum = 0;
		for (int i = 0, k = 0; i < n && k < m; i += step, k++) {
			System.arraycopy(pts, i * 3, p, k * 3, 3);
			sum += wts[i];
			cum[k] = sum;
			over[k] = true;
		}
		r.emitPoints = p;
		r.emitCumulative = cum;
		r.emitOver = over;
		r.emitSpacing = (float) hs;
		float y0 = Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
		for (int k = 0; k < m; k++) { y0 = Math.min(y0, p[k * 3 + 1]); y1 = Math.max(y1, p[k * 3 + 1]); }
		r.emitYMin = y0;
		r.emitYMax = y1;
	}

	/** 0..1: how strongly the air condenses, from how far the model's coldest air is past the dew point. */
	static double strength(VaporField f) {
		return smooth((f.maxCooling - VaporAero.DEW) / STRENGTH_SPAN);
	}

	/**
	 * Leading edge, trailing edge and upper surface of the wing at span station {@code z} into {@code out}; between strips (the
	 * fuselage gap) interpolated from the nearest strip on each side. False outside the span.
	 */
	static boolean section(VaporWing w, Integer[] order, double z, double[] out) {
		int below = -1, above = -1;
		for (int k : order) {
			if (Math.abs(z - w.z[k]) <= w.halfWidth[k]) {
				out[0] = w.xLe[k]; out[1] = w.xTe[k]; out[2] = w.y[k];
				return true;
			}
			if (w.z[k] < z) below = k;
			else if (above < 0) above = k;
		}
		if (below < 0 || above < 0) return false;
		double a = w.z[below] + w.halfWidth[below], b = w.z[above] - w.halfWidth[above], t = b > a ? (z - a) / (b - a) : .5;
		out[0] = w.xLe[below] + (w.xLe[above] - w.xLe[below]) * t;
		out[1] = w.xTe[below] + (w.xTe[above] - w.xTe[below]) * t;
		out[2] = w.y[below] + (w.y[above] - w.y[below]) * t;
		return true;
	}

	private static double smooth(double t) {
		t = Math.max(0, Math.min(1, t));
		return t * t * (3 - 2 * t);
	}

	/** Kelvin past the dew point for full strength. */
	static final double STRENGTH_SPAN = 1.2;
	static final int MAX_EMIT = 6000;

	@Override
	public VaporAeroResult call() {
		long t0 = System.nanoTime();
		VaporField f = VaporAero.field(wing, speed, load, 0);
		VaporMesh[] shells = new VaporMesh[ISO.length];
		if (buildShells && f.total() > 0) for (int i = 0; i < ISO.length; i++) shells[i] = VaporTets.extract(f, ISO[i], MAX_TRIANGLES / ISO.length);
		VaporAeroResult r = new VaporAeroResult(f, shells, ex, ey, ez, 0, mainKey, mainVersion);
		emission(f, r, wing);
		VaporCloudField visual = VaporCloudField.build(wing, strength(f));
		return r.completed(visual, (System.nanoTime() - t0) / 1e6);
	}
}
