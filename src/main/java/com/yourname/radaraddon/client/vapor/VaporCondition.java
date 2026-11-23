package com.yourname.radaraddon.client.vapor;

/**
 * VAPOR-1 card §3.2: when an aircraft shows wing vapour. Pure algorithm, no Minecraft types; tick quantities in, world frame,
 * blocks and seconds. No weather, biome or humidity (user 11-23): thresholds are fixed.
 * <ul>
 * <li>Load factor {@code n = dot(ω × v + (0, g, 0), up) / g} — no position differencing.</li>
 * <li>Speed gate {@code smoothstep(speedOn, 1.3 speedOn, V)}; altitude factor 1 → 0 from 120 to 260 blocks above sea level
 * when {@code altitudeFade}; zero below 6 blocks over the ground / water or outside the overworld.</li>
 * <li>Sheet {@code smoothstep(2.2, 4.7, n)}, tip {@code smoothstep(1.6, 4.1, n)}, times gate and altitude factor; once
 * showing, the threshold drops to 85 %. Smoothing: rise time constant 0.15 s, fall 0.4 s.</li>
 * </ul>
 */
public final class VaporCondition {
	public static final double G = 10.0;
	public static final double N_SHEET = 2.2, N_TIP = 1.6, RAMP = 2.5, HYSTERESIS = .85;
	public static final double TAU_UP = .15, TAU_DOWN = .4;
	public static final double MIN_CLEARANCE = 6, FADE_FROM = 120, FADE_TO = 260;

	private VaporCondition() {}

	public static double loadFactor(double vx, double vy, double vz, double wx, double wy, double wz,
			double ux, double uy, double uz, double g) {
		double ax = wy * vz - wz * vy, ay = wz * vx - wx * vz + g, az = wx * vy - wy * vx;
		return (ax * ux + ay * uy + az * uz) / g;
	}

	public static double smoothstep(double e0, double e1, double x) {
		if (e1 <= e0) return x >= e1 ? 1 : 0;
		double t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
		return t * t * (3 - 2 * t);
	}

	public static double speedGate(double speed, double speedOn) {
		return smoothstep(speedOn, 1.3 * speedOn, speed);
	}

	public static double altitudeFactor(double heightAboveSea, boolean fade) {
		if (!fade) return 1;
		return Math.max(0, Math.min(1, (FADE_TO - heightAboveSea) / (FADE_TO - FADE_FROM)));
	}

	/**
	 * One tick for one aircraft.
	 *
	 * @param clearance blocks from the aircraft's centre down to the ground / water below; +∞ when that column is not loaded
	 * @param overworld false in other dimensions (no vapour)
	 * @param dt seconds since the last step
	 */
	public static void step(VaporState s, double n, double speed, double clearance, double heightAboveSea, boolean overworld,
			double speedOn, boolean altitudeFade, double dt) {
		s.n = n;
		s.speed = speed;
		s.clearance = clearance;
		s.heightAboveSea = heightAboveSea;
		double scale = overworld && clearance >= MIN_CLEARANCE ? speedGate(speed, speedOn) * altitudeFactor(heightAboveSea, altitudeFade) : 0;
		double sheetTh = N_SHEET * (s.sheetOn ? HYSTERESIS : 1), tipTh = N_TIP * (s.tipOn ? HYSTERESIS : 1);
		s.sheetTarget = scale <= 0 ? 0 : smoothstep(sheetTh, sheetTh + RAMP, n) * scale;
		s.tipTarget = scale <= 0 ? 0 : smoothstep(tipTh, tipTh + RAMP, n) * scale;
		s.sheetOn = s.sheetTarget > 0;
		s.tipOn = s.tipTarget > 0;
		s.sheet = smooth(s.sheet, s.sheetTarget, dt);
		s.tip = smooth(s.tip, s.tipTarget, dt);
	}

	static double smooth(double value, double target, double dt) {
		double tau = target > value ? TAU_UP : TAU_DOWN;
		double next = value + (target - value) * (1 - Math.exp(-Math.max(0, dt) / tau));
		return next < 1e-4 && target == 0 ? 0 : next;
	}
}
