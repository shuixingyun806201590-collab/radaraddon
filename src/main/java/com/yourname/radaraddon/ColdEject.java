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
	 * RLV-4: eject only from a fast platform, hanging under the hull (down·worldDown >= MIN_DOWN_DOT) and with nothing in
	 * the first PATH_BLOCKS of the drop; otherwise the rail launch.
	 */
	public static boolean allowed(double platformSpeedBpt, double downDotWorldDown, boolean pathBlocked) {
		return use(platformSpeedBpt) && Double.isFinite(downDotWorldDown) && downDotWorldDown >= MIN_DOWN_DOT
				&& !pathBlocked;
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
