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

	@Override
	public VaporAeroResult call() {
		long t0 = System.nanoTime();
		VaporField f = VaporAero.field(wing, speed, load, 0);
		VaporMesh[] shells = new VaporMesh[ISO.length];
		if (f.total() > 0) for (int i = 0; i < ISO.length; i++) shells[i] = VaporTets.extract(f, ISO[i], MAX_TRIANGLES / ISO.length);
		return new VaporAeroResult(f, shells, ex, ey, ez, (System.nanoTime() - t0) / 1e6, mainKey, mainVersion);
	}
}
