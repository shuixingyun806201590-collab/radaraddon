package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4: reach of the AI tank's gun as a function of the target's height relative to the muzzle (pure). The CBC AP round of GV-3 leaves at
 * {@link #MUZZLE} blocks/tick with gravity {@link #G} and a drag deceleration of {@link #DRAG} × |v| per tick (CBC: a = −DRAG·v); at the maximum elevation {@link #ELEV_MAX_DEG}
 * the trajectory is integrated once and tabulated: {@link #maxRange} answers how far a target {@code dh} metres above (+) or below (−) the
 * muzzle can still be reached (the descending branch crossing), the "抢高地延伸射程" of PL-007 L6. Below {@link #DH_MIN} / above
 * {@link #DH_MAX} the table ends are used. Top-level class.
 */
public final class GroundBallistics {
	public static final double MUZZLE = 8.0, G = -0.05, DRAG = 0.01, ELEV_MAX_DEG = 14.0;
	public static final int DH_MIN = -80, DH_MAX = 80, MAX_TICKS = 400;
	private static final double[] RANGE = new double[DH_MAX - DH_MIN + 1];

	static {
		// trajectory at +14° in (horizontal x, vertical y), one point per tick
		double[] px = new double[MAX_TICKS + 1], py = new double[MAX_TICKS + 1];
		double vx = MUZZLE * Math.cos(Math.toRadians(ELEV_MAX_DEG)), vy = MUZZLE * Math.sin(Math.toRadians(ELEV_MAX_DEG));
		double x = 0.0, y = 0.0;
		int n = 0;
		for (int t = 0; t <= MAX_TICKS; t++) {
			px[t] = x;
			py[t] = y;
			n = t;
			if (t > 10 && y < DH_MIN - 1) break;
			double ax = -DRAG * vx, ay = G - DRAG * vy;   // CBC: drag × |v| along −v = −DRAG × v
			x += vx + 0.5 * ax;
			y += vy + 0.5 * ay;
			vx += ax;
			vy += ay;
		}
		for (int dh = DH_MIN; dh <= DH_MAX; dh++) {
			// farthest point where the shell is at or above dh (descending branch): linear crossing between samples
			double best = 0.0;
			for (int t = 1; t <= n; t++) {
				if (py[t - 1] >= dh && py[t] < dh) {
					double f = (py[t - 1] - dh) / (py[t - 1] - py[t]);
					best = Math.max(best, px[t - 1] + (px[t] - px[t - 1]) * f);
				} else if (py[t] >= dh) {
					best = Math.max(best, px[t]);
				}
			}
			RANGE[dh - DH_MIN] = best;
		}
	}

	private GroundBallistics() {
	}

	/** Horizontal reach (m) at +14° for a target {@code dh} m above the muzzle (negative = below; linear between whole metres). */
	public static double maxRange(double dh) {
		double d = Math.max(DH_MIN, Math.min(DH_MAX, dh)) - DH_MIN;
		int i = (int) Math.floor(d);
		if (i >= RANGE.length - 1) return RANGE[RANGE.length - 1];
		double f = d - i;
		return RANGE[i] * (1.0 - f) + RANGE[i + 1] * f;
	}

	/** Reach on the flat (dh = 0): about 390 m. */
	public static double flatRange() {
		return maxRange(0.0);
	}
}
