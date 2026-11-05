package com.yourname.radaraddon.crane;

/**
 * Micro-physics for a drawn rope (LIFT-1, user 11-03: "从挂钩右键后拉一个有微物理的绳子"): a chain of nodes with
 * Verlet motion under gravity and distance constraints, both ends pinned. Visual only (client), no game classes, so the
 * offline harness can run it. A rope longer than the gap sags and swings; as long as the gap or shorter it is a straight
 * line (it is taut: the pull is the server's business). Long-range attachments (no node farther from either end than
 * the rope between them) keep it from stretching under gravity - without them a long rope sagged like toothpaste
 * (user 11-03: "软的跟牙膏一样 绷不直").
 */
public final class CraneRopeSim {

	/** Visual gravity (blocks/s^2) and velocity kept per step (air drag). */
	public static final double GRAVITY = 14.0, DAMP = 0.96;

	private final int n;
	private final double[] x;
	private final double[] px;
	private boolean ready;

	public CraneRopeSim(int nodes) {
		this.n = Math.max(2, nodes);
		this.x = new double[n * 3];
		this.px = new double[n * 3];
	}

	public int nodes() {
		return n;
	}

	public double x(int i) {
		return x[i * 3];
	}

	public double y(int i) {
		return x[i * 3 + 1];
	}

	public double z(int i) {
		return x[i * 3 + 2];
	}

	/**
	 * One step: ends pinned at a and b, gravity along the unit (gx, gy, gz), rope {@code length} long, {@code dt} seconds
	 * (clamped), {@code iterations} constraint passes. The first call lays the rope straight between the ends.
	 */
	public void step(double ax, double ay, double az, double bx, double by, double bz, double gx, double gy, double gz,
			double length, double dt, int iterations) {
		double len = Math.max(1.0e-3, length);
		double cx = bx - ax, cy = by - ay, cz = bz - az;
		if (!ready || !finite() || cx * cx + cy * cy + cz * cz >= len * len) {
			// first call, or taut: straight between the ends, at rest
			for (int i = 0; i < n; i++) {
				double t = i / (double) (n - 1);
				set(x, i, ax + cx * t, ay + cy * t, az + cz * t);
				set(px, i, x[i * 3], x[i * 3 + 1], x[i * 3 + 2]);
			}
			ready = true;
			if (cx * cx + cy * cy + cz * cz >= len * len) {
				return;
			}
		}
		double h = Math.max(0.0, Math.min(dt, 0.05));
		double acc = GRAVITY * h * h;
		for (int i = 1; i < n - 1; i++) {
			int k = i * 3;
			for (int c = 0; c < 3; c++) {
				double v = (x[k + c] - px[k + c]) * DAMP;
				px[k + c] = x[k + c];
				x[k + c] += v + acc * (c == 0 ? gx : c == 1 ? gy : gz);
			}
		}
		set(x, 0, ax, ay, az);
		set(x, n - 1, bx, by, bz);
		double seg = len / (n - 1);
		for (int it = 0; it < Math.max(1, iterations); it++) {
			for (int i = 0; i < n - 1; i++) {
				int a = i * 3, b = (i + 1) * 3;
				double dx = x[b] - x[a], dy = x[b + 1] - x[a + 1], dz = x[b + 2] - x[a + 2];
				double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (d < 1.0e-9) {
					continue;
				}
				double f = (d - seg) / d;
				boolean pinA = i == 0, pinB = i + 1 == n - 1;
				double wa = pinA ? 0.0 : pinB ? 1.0 : 0.5, wb = pinB ? 0.0 : pinA ? 1.0 : 0.5;
				x[a] += dx * f * wa;
				x[a + 1] += dy * f * wa;
				x[a + 2] += dz * f * wa;
				x[b] -= dx * f * wb;
				x[b + 1] -= dy * f * wb;
				x[b + 2] -= dz * f * wb;
			}
			// long-range attachments: node i at most i segments from a and (n - 1 - i) from b
			for (int i = 1; i < n - 1; i++) {
				tether(i, ax, ay, az, i * seg);
				tether(i, bx, by, bz, (n - 1 - i) * seg);
			}
			set(x, 0, ax, ay, az);
			set(x, n - 1, bx, by, bz);
		}
	}

	private void tether(int i, double ox, double oy, double oz, double reach) {
		int k = i * 3;
		double dx = x[k] - ox, dy = x[k + 1] - oy, dz = x[k + 2] - oz;
		double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (d > reach && d > 1.0e-9) {
			double f = reach / d;
			x[k] = ox + dx * f;
			x[k + 1] = oy + dy * f;
			x[k + 2] = oz + dz * f;
		}
	}

	private boolean finite() {
		for (double v : x) {
			if (!Double.isFinite(v)) {
				return false;
			}
		}
		return true;
	}

	private static void set(double[] a, int i, double vx, double vy, double vz) {
		a[i * 3] = vx;
		a[i * 3 + 1] = vy;
		a[i * 3 + 2] = vz;
	}
}
