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

	/** VAPOR-P: the cells dense enough to release puffs, at most {@link #MAX_EMIT} (every k-th when there are more). */
	static void emission(VaporField f, VaporAeroResult r, double xMin, double zMin, double zMax) {
		int iMin = (int) Math.max(0, Math.ceil((xMin - f.ox) / f.h)), kMin = (int) Math.max(0, Math.ceil((zMin - f.oz) / f.h)),
				kMax = (int) Math.min(f.nz - 1, Math.floor((zMax - f.oz) / f.h));
		int dense = 0;
		for (int kk = kMin; kk <= kMax; kk++) for (int j = 0; j < f.ny; j++) for (int i = iMin; i < f.nx; i++)
			if (f.density[f.index(i, j, kk)] >= EMIT_MIN) dense++;
		int step = Math.max(1, (dense + MAX_EMIT - 1) / MAX_EMIT), n = (dense + step - 1) / step, k = 0, seen = 0;
		float[] pts = new float[n * 3], cum = new float[n];
		float sum = 0;
		for (int kk = kMin; kk <= kMax && k < n; kk++) for (int j = 0; j < f.ny && k < n; j++) for (int i = iMin; i < f.nx && k < n; i++) {
			float d = f.density[f.index(i, j, kk)];
			if (d < EMIT_MIN || seen++ % step != 0) continue;
			pts[k * 3] = (float) (f.ox + i * f.h);
			pts[k * 3 + 1] = (float) (f.oy + j * f.h);
			pts[k * 3 + 2] = (float) (f.oz + kk * f.h);
			// even out: dense cores no longer win most puffs, so the vapour spreads flat over the wing (F-15 reference)
			sum += Math.min(d, EMIT_FLAT);
			cum[k++] = sum;
		}
		r.emitPoints = k == n ? pts : java.util.Arrays.copyOf(pts, k * 3);
		r.emitCumulative = k == n ? cum : java.util.Arrays.copyOf(cum, k);
	}

	static final float EMIT_MIN = .12f, EMIT_FLAT = .35f;
	static final int MAX_EMIT = 6000;

	@Override
	public VaporAeroResult call() {
		long t0 = System.nanoTime();
		VaporField f = VaporAero.field(wing, speed, load, 0);
		VaporMesh[] shells = new VaporMesh[ISO.length];
		if (f.total() > 0) for (int i = 0; i < ISO.length; i++) shells[i] = VaporTets.extract(f, ISO[i], MAX_TRIANGLES / ISO.length);
		VaporAeroResult r = new VaporAeroResult(f, shells, ex, ey, ez, (System.nanoTime() - t0) / 1e6, mainKey, mainVersion);
		// sheet puffs only over the wing and just behind it, inside the span: the tip vortices have their own emitters
		double xMin = Double.MAX_VALUE, zMin = Double.MAX_VALUE, zMax = -Double.MAX_VALUE, chord = 0;
		for (int i = 0; i < wing.count; i++) {
			xMin = Math.min(xMin, wing.xTe[i]);
			zMin = Math.min(zMin, wing.z[i] - wing.halfWidth[i]);
			zMax = Math.max(zMax, wing.z[i] + wing.halfWidth[i]);
			chord = Math.max(chord, wing.chord(i));
		}
		emission(f, r, xMin - .25 * chord, zMin + .3, zMax - .3);
		return r;
	}
}
