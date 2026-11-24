package com.yourname.radaraddon.client.vapor;

/**
 * VAPOR-3D: a condensation density grid around one aircraft's wings, in the aero frame (x = chord towards the nose, y = up,
 * z = span; blocks). Point (i, j, k) is at {@code origin + (i, j, k) * h}; {@code density} is 0..1, indexed
 * {@code (k * ny + j) * nx + i}. The tip vortex strengths ride along for the tubes. Immutable once built; pure data.
 */
public final class VaporField {
	public final int nx, ny, nz;
	public final double ox, oy, oz, h;
	public final float[] density;
	/** Circulation (m²/s) rolled up into the left / right tip vortex, and the speed it was built for. */
	public final double tipGammaLeft, tipGammaRight, speed;
	/** Highest adiabatic cooling found on the grid (K), for the read-out. */
	public final double maxCooling;

	public VaporField(int nx, int ny, int nz, double ox, double oy, double oz, double h, float[] density,
			double tipGammaLeft, double tipGammaRight, double speed, double maxCooling) {
		this.nx = nx;
		this.ny = ny;
		this.nz = nz;
		this.ox = ox;
		this.oy = oy;
		this.oz = oz;
		this.h = h;
		this.density = density;
		this.tipGammaLeft = tipGammaLeft;
		this.tipGammaRight = tipGammaRight;
		this.speed = speed;
		this.maxCooling = maxCooling;
	}

	public int index(int i, int j, int k) { return (k * ny + j) * nx + i; }

	public float at(int i, int j, int k) {
		if (i < 0 || j < 0 || k < 0 || i >= nx || j >= ny || k >= nz) return 0;
		return density[index(i, j, k)];
	}

	/** Sum of density times cell volume (block³): how much cloud there is. */
	public double total() {
		double s = 0;
		for (float d : density) s += d;
		return s * h * h * h;
	}
}
