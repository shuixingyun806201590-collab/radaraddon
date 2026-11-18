package com.yourname.radaraddon.turret;

/**
 * TURRET-P5: the arithmetic of the weight an active turret owes its ship. The turret's blocks leave the shipyard (a part
 * entity; the guns: CBC's cannon entities), so VS no longer counts their mass; while the turret is active that weight is
 * put back as a force at the centre of what left ({@code VsPhysics.turretLoad}). What left is found from two readings of
 * the ship's mass and centre of mass, before and after - no block is weighed by itself.
 * <p>Frame: every centre of mass comes from {@code VsPhysics.centerOfMassInShip} (shipyard, block centres at + 0.5) and
 * the pivot is the centre of the pivot cell (+ 0.5). Shipyard coordinates are of the order of 1e7, so everything is taken
 * relative to the pivot before it is multiplied, and kept (and saved) that way.
 * Pure Java. Top-level class.
 */
public final class TurretBallast {
	private TurretBallast() {}

	/** m/s², as VS pulls a ship down (measured in the real client, TURRET-P5 card §2). */
	public static final double GRAVITY = 10.0;
	/** Below this much mass (kg) nothing left worth a load. */
	public static final double MIN_MASS = 0.5;
	/** Ticks a part (or gun) entity may be missing before its load is taken back (the ring's own "lost" warning: 10 s). */
	public static final long MISSING_TICKS = 200L;

	/**
	 * What left the ship between two readings: {mass, rx, ry, rz} - its mass {@code m0 − m1} and its centre of mass
	 * relative to {@code pivot}. Null (no load): a reading that is not finite, or less than {@link #MIN_MASS} left.
	 */
	public static double[] removed(double m0, double[] c0, double m1, double[] c1, double[] pivot) {
		if (!finite(m0) || !finite(m1) || !finite(c0) || !finite(c1) || !finite(pivot) || !(m1 > 0.0)) {
			return null;
		}
		double dm = m0 - m1;
		if (!(dm > MIN_MASS)) {
			return null;
		}
		double[] out = new double[4];
		out[0] = dm;
		for (int i = 0; i < 3; i++) {
			out[i + 1] = (m0 * (c0[i] - pivot[i]) - m1 * (c1[i] - pivot[i])) / dm;
		}
		return out;
	}

	/**
	 * Where a centre built at {@code rel} from the pivot lies with the turret at {@code yawDeg}: turned about the pivot's
	 * vertical as {@code TurretRingBlockEntity.rotation} turns the turret (yaw 90 takes +Z to −X), then the pivot added.
	 */
	public static double[] point(double[] rel, double[] pivot, double yawDeg) {
		double a = Math.toRadians(yawDeg), c = Math.cos(a), s = Math.sin(a);
		return new double[] {pivot[0] + rel[0] * c - rel[2] * s, pivot[1] + rel[1], pivot[2] + rel[0] * s + rel[2] * c};
	}

	/** Newtons for {@code massKg} of which {@code blocksNow} of the {@code blocksAtActivation} blocks are still there (by count: a single block's mass is not known). */
	public static double weight(double massKg, int blocksNow, int blocksAtActivation) {
		if (!(massKg > 0.0) || !finite(massKg) || blocksNow <= 0 || blocksAtActivation <= 0) {
			return 0.0;
		}
		return GRAVITY * massKg * Math.min(blocksNow, blocksAtActivation) / blocksAtActivation;
	}

	/** The centre of mass a ship of mass {@code m1} at {@code c1} has in effect with {@code dm} more at {@code p} (for the checks and the log). */
	public static double[] effectiveCom(double m1, double[] c1, double dm, double[] p) {
		double[] out = new double[3];
		for (int i = 0; i < 3; i++) {
			out[i] = p[i] + m1 * (c1[i] - p[i]) / (m1 + dm);
		}
		return out;
	}

	/**
	 * Only a ship that stands on nothing of ours gets the load: wheels, tracks and legs spread the ship's mass over their
	 * springs from VS's own mass and centre of mass, so the vehicle already rides as before - a force they do not know of
	 * would sink it and lean it toward the turret.
	 */
	public static boolean applies(boolean hasWheels, boolean hasFeet) {
		return !hasWheels && !hasFeet;
	}

	/** The load is said while the entity that carries the mass is there, or has been missing for less than {@link #MISSING_TICKS}. */
	public static boolean say(boolean bound, long missingTicks) {
		return bound || missingTicks < MISSING_TICKS;
	}

	private static boolean finite(double v) {
		return !Double.isNaN(v) && !Double.isInfinite(v);
	}

	private static boolean finite(double[] v) {
		return v != null && v.length >= 3 && finite(v[0]) && finite(v[1]) && finite(v[2]);
	}
}
