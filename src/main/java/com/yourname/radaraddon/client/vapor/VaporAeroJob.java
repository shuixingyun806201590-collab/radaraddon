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

	public VaporAeroJob(VaporWing wing, double speed, double load, double[] ex, double[] ey, double[] ez, long mainKey, int mainVersion) {
		this.wing = wing;
		this.speed = speed;
		this.load = load;
		this.ex = ex;
		this.ey = ey;
		this.ez = ez;
		this.mainKey = mainKey;
		this.mainVersion = mainVersion;
	}

	/**
	 * VAPOR-P: the cells that release puffs, at most {@link #MAX_EMIT} (every k-th when there are more), each weighted by how much
	 * vapour it should give. User 11-24: the first version cut the cloud with a hard threshold, a flat plateau and box clips (behind
	 * the trailing edge, inside the span); since puffs stay in the air the aircraft leaves, every straight cut became a straight
	 * edge of the curtain and the cloud read as rectangles. Every edge is now a ramp: density eased in from {@link #EMIT_MIN} to
	 * {@link #EMIT_FULL} (compressed, so dense cores do not dominate either), faded out over {@link #AFT_FADE} chords behind the
	 * trailing edge and over {@link #SPAN_FADE} blocks towards the span ends, and lowered to {@link #BODY} over the fuselage.
	 */
	static void emission(VaporField f, VaporAeroResult r, VaporWing w) {
		double xTe = Double.MAX_VALUE, zLo = Double.MAX_VALUE, zHi = -Double.MAX_VALUE, chord = 0;
		for (int i = 0; i < w.count; i++) {
			xTe = Math.min(xTe, w.xTe[i]);
			zLo = Math.min(zLo, w.z[i] - w.halfWidth[i]);
			zHi = Math.max(zHi, w.z[i] + w.halfWidth[i]);
			chord = Math.max(chord, w.chord(i));
		}
		double aft = Math.max(.5, AFT_FADE * chord);
		// over the fuselage (span stations no strip covers) the body carries the bridged lift but condenses less than the wing
		float[] cover = new float[f.nz];
		for (int k = 0; k < f.nz; k++) {
			double z = f.oz + k * f.h, gap = Double.MAX_VALUE;
			for (int i = 0; i < w.count; i++) gap = Math.min(gap, Math.max(0, Math.abs(z - w.z[i]) - w.halfWidth[i]));
			cover[k] = (float) (BODY + (1 - BODY) * smooth(1 - gap / .75));
		}
		int dense = 0;
		for (int k = 0; k < f.nz; k++) for (int j = 0; j < f.ny; j++) for (int i = 0; i < f.nx; i++)
			if (weight(f, i, j, k, xTe, aft, zLo, zHi) * cover[k] >= .02f) dense++;
		int step = Math.max(1, (dense + MAX_EMIT - 1) / MAX_EMIT), n = (dense + step - 1) / step, c = 0, seen = 0;
		float[] pts = new float[n * 3], cum = new float[n];
		boolean[] over = new boolean[n];
		float sum = 0;
		for (int k = 0; k < f.nz && c < n; k++) for (int j = 0; j < f.ny && c < n; j++) for (int i = 0; i < f.nx && c < n; i++) {
			float wt = weight(f, i, j, k, xTe, aft, zLo, zHi) * cover[k];
			if (wt < .02f || seen++ % step != 0) continue;
			pts[c * 3] = (float) (f.ox + i * f.h);
			pts[c * 3 + 1] = (float) (f.oy + j * f.h);
			pts[c * 3 + 2] = (float) (f.oz + k * f.h);
			over[c] = f.ox + i * f.h >= xTe;
			sum += wt;
			cum[c++] = sum;
		}
		r.emitPoints = c == n ? pts : java.util.Arrays.copyOf(pts, c * 3);
		r.emitCumulative = c == n ? cum : java.util.Arrays.copyOf(cum, c);
		r.emitOver = c == n ? over : java.util.Arrays.copyOf(over, c);
	}

	/** Emission weight of one cell, 0..1; 0 = releases nothing. */
	static float weight(VaporField f, int i, int j, int k, double xTe, double aft, double zLo, double zHi) {
		float d = f.density[f.index(i, j, k)];
		if (d <= EMIT_MIN) return 0;
		double x = f.ox + i * f.h, z = f.oz + k * f.h;
		double fx = smooth((x - (xTe - aft)) / aft), fz = smooth(Math.min(z - zLo, zHi - z) / SPAN_FADE);
		double wt = Math.pow(smooth((d - EMIT_MIN) / (EMIT_FULL - EMIT_MIN)), .6) * fx * fz;
		return wt < .02 ? 0 : (float) wt;
	}

	private static double smooth(double t) {
		t = Math.max(0, Math.min(1, t));
		return t * t * (3 - 2 * t);
	}

	static final float EMIT_MIN = .04f, EMIT_FULL = .5f;
	static final double AFT_FADE = .6, SPAN_FADE = 1.5;
	/** Emission weight over the fuselage relative to the wing. */
	static final double BODY = .3;
	static final int MAX_EMIT = 6000;

	@Override
	public VaporAeroResult call() {
		long t0 = System.nanoTime();
		VaporField f = VaporAero.field(wing, speed, load, 0);
		VaporMesh[] shells = new VaporMesh[ISO.length];
		if (f.total() > 0) for (int i = 0; i < ISO.length; i++) shells[i] = VaporTets.extract(f, ISO[i], MAX_TRIANGLES / ISO.length);
		VaporAeroResult r = new VaporAeroResult(f, shells, ex, ey, ez, (System.nanoTime() - t0) / 1e6, mainKey, mainVersion);
		emission(f, r, wing);
		return r;
	}
}
