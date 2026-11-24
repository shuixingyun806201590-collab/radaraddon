package com.yourname.radaraddon.client.vapor;

/**
 * VAPOR-1: one wing tip's vortex line, world points recorded once a tick with the tick transform (at most {@link #MAX}, newest
 * last). Each point keeps its own life (s) and opacity from the tip intensity it was made with. Plain mutable data.
 */
public final class VaporTrail {
	public static final int MAX = 48;
	final double[] x = new double[MAX], y = new double[MAX], z = new double[MAX], time = new double[MAX];
	final float[] life = new float[MAX], alpha = new float[MAX];
	/** VAPOR-3D: tip-vortex circulation (m²/s) and initial core radius (blocks) at the point's birth; 0 in flat mode. */
	final float[] gamma = new float[MAX], core = new float[MAX];
	int head, count;

	void push(double px, double py, double pz, double tick, float lifeSeconds, float a) {
		push(px, py, pz, tick, lifeSeconds, a, 0, 0);
	}

	void push(double px, double py, double pz, double tick, float lifeSeconds, float a, float g, float c) {
		head = (head + 1) % MAX;
		x[head] = px; y[head] = py; z[head] = pz; time[head] = tick; life[head] = lifeSeconds; alpha[head] = a; gamma[head] = g; core[head] = c;
		if (count < MAX) count++;
	}

	/** Index of the point {@code age} pushes ago (0 = newest). */
	int at(int age) { return ((head - age) % MAX + MAX) % MAX; }

	/** Drops points older than their life from the old end. */
	void prune(double tick) {
		while (count > 0) {
			int i = at(count - 1);
			if ((tick - time[i]) / 20.0 < life[i]) break;
			count--;
		}
	}

	void clear() { count = 0; }
}
