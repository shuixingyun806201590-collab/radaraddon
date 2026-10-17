package com.yourname.radaraddon.ai.acm;

/**
 * Point-mass missile energy model (speed along the path only), matching the sealed kernel's aero branch:
 * powered: v += thrustAt(age) - c*rho*v^2, capped at maxSpeed + launch-platform speed;
 * coasting: v -= c*rho*v^2 and v <= v_burnout * coastDrag^n. rho is FlightKernelWork.density(y).
 * Pure; no Minecraft types. Used for time-to-go, launch-age estimates and post-launch support.
 */
public final class AcmMissileModel {
	public static final int HORIZON = 1200;
	public static final double GRAVITY_BPT = 0.025;

	private AcmMissileModel() {
	}

	public static double density(double y) {
		double above = Math.max(0.0, y - 63.0);
		double d = 1.0 - above / 2300.0;
		return d < 0.58 ? 0.58 : (d > 1.0 ? 1.0 : d);
	}

	/**
	 * One tick of speed. {@code coastCap0}/{@code coastN}: burnout speed and ticks since burnout
	 * (ignored while powered).
	 */
	public static double step(AcmMissileSpec s, int age, double v, double stack, double coastCap0, int coastN,
			double rho, double sinClimb) {
		double next = v;
		boolean powered = age < s.burnTicks;
		if (powered) next += s.thrustAt(age);
		next -= s.dragCoeff * rho * next * next;
		next -= GRAVITY_BPT * sinClimb;
		if (powered) {
			double cap = s.maxSpeed + Math.max(0.0, stack);
			if (next > cap) next = cap;
		} else {
			double cap = coastCap0 * Math.pow(s.coastDrag, coastN);
			if (next > cap) next = cap;
		}
		return next < 0.0 ? 0.0 : next;
	}

	/** Speed after {@code ticks} ticks from launch at {@code v0}. */
	public static double speedAt(AcmMissileSpec s, int ticks, double v0, double stack, double alt) {
		double rho = density(alt);
		double v = v0;
		double burnout = v0;
		for (int t = 0; t < ticks; t++) {
			if (t == s.burnTicks) burnout = v;
			v = step(s, t, v, stack, burnout, Math.max(0, t - s.burnTicks), rho, 0.0);
		}
		return v;
	}

	/** Path length flown {@code ticks} ticks after launch at {@code v0}. */
	public static double flown(AcmMissileSpec s, int ticks, double v0, double stack, double alt) {
		double rho = density(alt);
		double v = v0;
		double burnout = v0;
		double d = 0.0;
		int n = Math.min(ticks, HORIZON);
		for (int t = 0; t < n; t++) {
			if (t == s.burnTicks) burnout = v;
			v = step(s, t, v, stack, burnout, Math.max(0, t - s.burnTicks), rho, 0.0);
			d += v;
		}
		return d;
	}

	/**
	 * Launch age guessed from what can be seen: motor burning or not, and observed speed.
	 * Burning: first age reaching the observed speed (or mid-plateau). Coasting: burnout + decay time.
	 */
	public static int estimateAge(AcmMissileSpec s, double observedSpeed, boolean burning, double v0, double alt) {
		double rho = density(alt);
		double v = v0;
		double burnout = v0;
		int firstAtSpeed = -1;
		for (int t = 0; t < HORIZON; t++) {
			if (t == s.burnTicks) burnout = v;
			v = step(s, t, v, 0.0, burnout, Math.max(0, t - s.burnTicks), rho, 0.0);
			int age = t + 1;
			if (burning) {
				if (age >= s.burnTicks) break;
				if (firstAtSpeed < 0 && v >= observedSpeed - 0.02) firstAtSpeed = age;
			} else if (age > s.burnTicks && v <= observedSpeed + 0.02) {
				return age;
			}
		}
		if (burning) {
			if (firstAtSpeed < 0) return Math.max(0, s.burnTicks / 2);
			// On the speed plateau the age is ambiguous: assume halfway between reaching it and burnout.
			if (observedSpeed >= s.maxSpeed - 0.05) return (firstAtSpeed + s.burnTicks) / 2;
			return firstAtSpeed;
		}
		return s.burnTicks + 200;
	}

	/**
	 * Ticks until the missile (now at {@code age}, {@code speed}) covers {@code range} while the target opens
	 * at {@code awaySpeed} blocks/tick along the line of sight. +Infinity when it runs out of energy
	 * (below control speed or no longer gaining) or exceeds its remaining flight envelope.
	 */
	public static double timeToGo(AcmMissileSpec s, int age, double speed, double range, double awaySpeed,
			double alt, double flownSoFar) {
		if (!(range >= 0.0) || !Double.isFinite(speed)) return Double.POSITIVE_INFINITY;
		double rho = density(alt);
		double v = speed;
		double burnout = speed;
		int coastStart = age >= s.burnTicks ? age : s.burnTicks;
		double gap = range;
		double flown = Math.max(0.0, flownSoFar);
		for (int t = 0; t < HORIZON; t++) {
			int a = age + t;
			if (a == s.burnTicks) {
				burnout = v;
				coastStart = a;
			}
			v = step(s, a, v, 0.0, burnout, Math.max(0, a - coastStart), rho, 0.0);
			gap -= v - awaySpeed;
			flown += v;
			if (gap <= 0.0) return t + 1;
			if (flown > s.maxFly) return Double.POSITIVE_INFINITY;
			if (a >= s.burnTicks && (v < s.minControlSpeed || v <= awaySpeed)) return Double.POSITIVE_INFINITY;
		}
		return Double.POSITIVE_INFINITY;
	}
}
