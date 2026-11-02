package com.yourname.radaraddon;

/**
 * RLV-3 cold eject for rack AAMs (pure, javac-testable). User 11-02 on the RLV-2 demo: the round "is thrown out hard"
 * and passes through the aircraft. The rack launch gave the round +40 m/s along the rack, a +0.32..2.1 b/t barrel boost
 * and a 0.55-block jump, and the arrow drag (x0.99 a tick) then slowed it so the aircraft caught up with it.
 *
 * <p>Now, from a platform moving at least {@link #MIN_PLATFORM_BPT}: the round keeps the platform's point velocity, gets
 * {@link #EJECT_BPT} away from the hull (ship "down"), falls with a light drag until the motor lights, and at ignition
 * its path is turned 20% back toward the rack axis (guidance and the motor boost take over from there). Turning it
 * further (50% was tried) stops the inherited sink, and an aircraft sinking while it pulls up then lands on the round
 * (RlvSim: 9 contacts at 50%, 0 at 20%). Slower or
 * ground platforms keep the old rail launch: an eject would drop the round onto the ground before ignition.
 */
public final class ColdEject {
	/** 4 m/s push away from the hull. */
	public static final double EJECT_BPT = 0.2;
	/** 20 m/s: below this the platform is parked / hovering / a ground rack and keeps the rail launch. */
	public static final double MIN_PLATFORM_BPT = 1.0;
	/** Vanilla AbstractArrow air drag per tick. */
	public static final double ARROW_DRAG = 0.99;
	/** Unpowered round's drag per tick (a missile is not an arrow; the aircraft has no such drag either). */
	public static final double FREEFALL_DRAG = 0.998;
	/** At ignition the velocity direction moves this far toward the rack axis (0.5 put the round under a sinking aircraft). */
	public static final double IGNITE_ALIGN = 0.2;

	private ColdEject() {}

	public static boolean use(double platformSpeedBpt) {
		return Double.isFinite(platformSpeedBpt) && platformSpeedBpt >= MIN_PLATFORM_BPT;
	}

	/** RLV-4: ship "down" must point at least 60 deg toward world down (no eject upward from a rolled / inverted aircraft). */
	public static final double MIN_DOWN_DOT = 0.5;
	/** RLV-4: the eject path below the seat that must be free (deck, carrier, ground, other ships). */
	public static final double PATH_BLOCKS = 5.0;

	/**
	 * RLV-6: eject from any ship-borne rack hanging under the hull (down·worldDown >= MIN_DOWN_DOT) with a free drop path
	 * (which already rules out ground racks, parked aircraft and decks); otherwise the rail launch. The 20 m/s floor of
	 * RLV-3 is gone: a hovering helicopter (user 11-03: "还是很像直直被扔出去的", tested hovering) took the rail launch.
	 */
	public static boolean allowed(double downDotWorldDown, boolean pathBlocked) {
		return Double.isFinite(downDotWorldDown) && downDotWorldDown >= MIN_DOWN_DOT && !pathBlocked;
	}

	/** RLV-6: slide off the rail along the rack axis for a slow platform: 12 m/s when hovering, 0 at 20 m/s and up. */
	public static final double SLIDE_MAX_BPT = 0.6;

	/** Slide speed (b/t, along the rack axis) for a platform moving {@code alongAxisBpt} along that axis. */
	public static double slideBpt(double alongAxisBpt) {
		if (!Double.isFinite(alongAxisBpt)) return SLIDE_MAX_BPT;
		double k = 1.0 - alongAxisBpt / MIN_PLATFORM_BPT;
		return SLIDE_MAX_BPT * Math.max(0.0, Math.min(1.0, k));
	}

	/** Ticks of the motor boost (the AAM trail procedures boost while fadongji1 <= 10). */
	public static final int BOOST_TICKS = 10;

	/**
	 * RLV-6: per-tick boost factor ramped up over the boost: tick k of {@link #BOOST_TICKS} gets base^(10k/55), so the
	 * product over the 10 ticks is base^10, the same final speed as ten equal steps, but it starts gently instead of
	 * jumping +17% in the first tick (the "thrown out" look).
	 */
	public static double rampFactor(double base, int k) {
		if (!(base > 0.0) || !Double.isFinite(base) || k < 1 || k > BOOST_TICKS) return base;
		double sum = BOOST_TICKS * (BOOST_TICKS + 1) / 2.0;
		return Math.pow(base, BOOST_TICKS * k / sum);
	}

	/**
	 * RLV-6: one motor tick for an ejected round: the speed the boost adds goes along the rack axis (the missile's nose),
	 * not along the current (dropping) velocity, so the path curves from the drop back up instead of a hard straight
	 * line along the drop. {@code capMul} limits the factor (Inf = none).
	 */
	public static double[] motorStep(double vx, double vy, double vz, double ax, double ay, double az, double base, int k,
			double capMul) {
		double sp = Math.sqrt(vx * vx + vy * vy + vz * vz);
		double al = Math.sqrt(ax * ax + ay * ay + az * az);
		double f = rampFactor(base, k);
		if (Double.isFinite(capMul) && capMul > 0.0) f = Math.min(f, capMul);
		if (!(sp > 1.0e-9) || !(al > 1.0e-9) || !Double.isFinite(sp) || !Double.isFinite(al) || !Double.isFinite(f)) {
			return new double[] { vx * f, vy * f, vz * f };
		}
		double dv = sp * (f - 1.0);
		return new double[] { vx + ax / al * dv, vy + ay / al * dv, vz + az / al * dv };
	}

	/** RLV-6: release velocity with the slow-platform slide along the rack axis {@code a} (unit, world). */
	public static double[] releaseVelocity(double px, double py, double pz, double dx, double dy, double dz,
			double ax, double ay, double az, double slide) {
		double[] v = releaseVelocity(px, py, pz, dx, dy, dz);
		double al = Math.sqrt(ax * ax + ay * ay + az * az);
		if (!(al > 1.0e-6) || !Double.isFinite(al) || !(slide > 0.0) || !Double.isFinite(slide)) return v;
		return new double[] { v[0] + ax / al * slide, v[1] + ay / al * slide, v[2] + az / al * slide };
	}

	/** Release velocity: platform point velocity + eject along {@code down} (unit, world). */
	public static double[] releaseVelocity(double px, double py, double pz, double dx, double dy, double dz) {
		double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (!(l > 1.0e-6) || !Double.isFinite(l)) {
			dx = 0.0;
			dy = -1.0;
			dz = 0.0;
			l = 1.0;
		}
		return new double[] { px + dx / l * EJECT_BPT, py + dy / l * EJECT_BPT, pz + dz / l * EJECT_BPT };
	}

	/** Factor applied after the arrow tick during freefall so the round loses FREEFALL_DRAG, not ARROW_DRAG. */
	public static double freefallDragFix() {
		return FREEFALL_DRAG / ARROW_DRAG;
	}

	/** Velocity at ignition: same speed, direction moved {@link #IGNITE_ALIGN} of the way from the path to the rack axis. */
	public static double[] igniteVelocity(double vx, double vy, double vz, double ax, double ay, double az) {
		double sp = Math.sqrt(vx * vx + vy * vy + vz * vz);
		double al = Math.sqrt(ax * ax + ay * ay + az * az);
		if (!(sp > 1.0e-6) || !(al > 1.0e-6) || !Double.isFinite(sp) || !Double.isFinite(al)) return new double[] { vx, vy, vz };
		double dx = vx / sp + (ax / al - vx / sp) * IGNITE_ALIGN;
		double dy = vy / sp + (ay / al - vy / sp) * IGNITE_ALIGN;
		double dz = vz / sp + (az / al - vz / sp) * IGNITE_ALIGN;
		double dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (!(dl > 1.0e-6)) return new double[] { vx, vy, vz };
		return new double[] { dx / dl * sp, dy / dl * sp, dz / dl * sp };
	}
}
