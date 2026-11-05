package com.yourname.radaraddon.crane;

/**
 * RIG-9 (user 11-05: "吊机的吊绳可以让玩家攀爬 同时当吊臂移动时在绳子上的玩家也能跟着一起动和旋转"): the pure math of climbing
 * a crane rope - the player's body axis against a rope segment, grabbing, holding on, and following the rope as the crane
 * moves. Plain doubles (offline tests run it through javac). A rope is the segment top a .. bottom b (world); a player is
 * the vertical axis from feet + AXIS_LO to feet + AXIS_HI. Top-level class.
 */
public final class CraneRopeClimbMath {
	private CraneRopeClimbMath() {}

	/** Player axis to rope: grab within GRAB, held at most HOLD off it, let go beyond LET_GO; server "near" radius. */
	public static final double GRAB = 0.45, HOLD = 0.3, LET_GO = 1.0, SERVER_NEAR = 0.75;
	/**
	 * Backing off lets go past this (review 2: vanilla ladder physics moves at most 0.15 a tick, so from HOLD one tick
	 * crosses it - GRAB would never be crossed with the hold pulling back to HOLD every tick).
	 */
	public static final double LET_GO_BACK = HOLD + 0.05;
	/**
	 * A sling is climbable when its chord is at least its length minus this: the craft hangs on it. The same value as
	 * CraneLiftOps.SLACK (CraneRigLift.loadResting: every chord shorter = set down; review 4).
	 */
	public static final double SLACK = 0.3;
	/** The server counts a player near a rope as climbing only while not falling faster than this a tick (review 6). */
	public static final double SERVER_DROP = 0.2;
	/** Room left under the hoist rope's top (the guide sheave) for the player: a haul-in presses them down to it. */
	public static final double TOP_GAP = 1.9;
	/**
	 * On the ground a player grabs only walking at the rope (within 60 deg) with the rope at chest height (CHEST - CHEST_TOL
	 * above the feet or higher); in the air with it at knee height or higher (review 7: a hop by a sling's attach point does
	 * not catch). A hoist rope is grabbed only with the feet at most FOOT_UNDER below its bottom (the hook's top: not inside
	 * the hook block - review 10).
	 */
	public static final double FACE_COS = 0.5, CHEST = 0.9, CHEST_TOL = 0.25, KNEE = 0.5, FOOT_UNDER = 0.2;
	/** The player's body axis above the feet. */
	public static final double AXIS_LO = 0.1, AXIS_HI = 1.7;
	/** Ticks after letting go before the same player grabs again. */
	public static final int COOLDOWN = 10;

	/**
	 * Closest points of the rope segment a(top)..b(bottom) and the player axis p..q: {t, u, distance}, t the rope point's
	 * fraction from the bottom b (0 = b, 1 = a), u the axis point's fraction from p. Parallel segments: the axis middle
	 * projected onto the rope (Ericson, Real-Time Collision Detection 5.1.9).
	 */
	public static double[] closest(double[] a, double[] b, double[] p, double[] q) {
		double[] d1 = sub(a, b), d2 = sub(q, p), r = sub(b, p);
		double aa = dot(d1, d1), ee = dot(d2, d2), f = dot(d2, r);
		double s, t;
		if (aa <= 1e-12 && ee <= 1e-12) {
			s = 0;
			t = 0;
		} else if (aa <= 1e-12) {
			s = 0;
			t = clamp(f / ee);
		} else {
			double c = dot(d1, r);
			if (ee <= 1e-12) {
				t = 0;
				s = clamp(-c / aa);
			} else {
				double bb = dot(d1, d2), den = aa * ee - bb * bb;
				if (den <= 1e-12 * aa * ee) {
					// parallel: the axis middle onto the rope, then the axis point nearest that
					double[] mid = lerp(p, q, 0.5);
					s = clamp(dot(sub(mid, b), d1) / aa);
				} else {
					s = clamp((bb * f - c * ee) / den);
				}
				t = (bb * s + f) / ee;
				if (t < 0) {
					t = 0;
					s = clamp(-c / aa);
				} else if (t > 1) {
					t = 1;
					s = clamp((bb - c) / aa);
				}
			}
		}
		double[] c1 = lerp(b, a, s), c2 = lerp(p, q, t);
		return new double[] {s, t, Math.sqrt(dist2(c1, c2))};
	}

	/** {@link #closest} for a player whose feet are at {@code feet}. */
	public static double[] toPlayer(double[] a, double[] b, double[] feet) {
		return closest(a, b, new double[] {feet[0], feet[1] + AXIS_LO, feet[2]}, new double[] {feet[0], feet[1] + AXIS_HI, feet[2]});
	}

	/**
	 * Where the player at {@code pos} (feet) goes when the rope moves from a0..b0 to a1..b1 and the hook turns by dYaw
	 * (MC degrees): the point held (the feet projected onto the old rope) moves with the rope - a hoist rope keeps its
	 * distance from the hook (the rope runs over the sheave: what is between hand and hook stays), at most the new length
	 * minus TOP_GAP; a sling keeps its fraction - and the player's horizontal offset from it turns with the hook. Returns
	 * the displacement {dx, dy, dz, pressed}: pressed = 1 when TOP_GAP held a hoist rope's point down (review 10).
	 */
	public static double[] follow(double[] a0, double[] b0, double[] a1, double[] b1, boolean hoist, double[] pos, double dYaw) {
		double[] d0 = sub(a0, b0);
		double l0 = Math.sqrt(dot(d0, d0));
		double t0 = l0 < 1e-9 ? 0 : clamp(dot(sub(pos, b0), d0) / (l0 * l0));
		double[] q0 = lerp(b0, a0, t0);
		double[] d1 = sub(a1, b1);
		double l1 = Math.sqrt(dot(d1, d1));
		double[] q1;
		boolean pressed = false;
		if (hoist) {
			double room = Math.max(0.0, l1 - TOP_GAP);
			pressed = t0 * l0 > room;
			double s = Math.min(t0 * l0, room);
			q1 = l1 < 1e-9 ? b1.clone() : new double[] {b1[0] + d1[0] / l1 * s, b1[1] + d1[1] / l1 * s, b1[2] + d1[2] / l1 * s};
		} else {
			q1 = lerp(b1, a1, t0);
		}
		double[] off = rotYaw(pos[0] - q0[0], pos[2] - q0[2], dYaw);
		return new double[] {q1[0] + off[0] - pos[0], q1[1] - q0[1], q1[2] + off[1] - pos[2], pressed ? 1.0 : 0.0};
	}

	/** The y of the rope point nearest the player's chest (feet + CHEST): right for a slanted rope too (review 3). */
	public static double ropeY(double[] a, double[] b, double[] feet) {
		double[] d = sub(a, b);
		double ll = dot(d, d);
		double[] chest = {feet[0], feet[1] + CHEST, feet[2]};
		double t = ll < 1e-12 ? 0 : clamp(dot(sub(chest, b), d) / ll);
		return b[1] + d[1] * t;
	}

	/** MC yaw (degrees) of a horizontal direction: 0 = +Z, 90 = -X. */
	public static double yawOf(double x, double z) {
		return Math.toDegrees(Math.atan2(-x, z));
	}

	/** Degrees wrapped into [-180, 180). */
	public static double wrap(double deg) {
		double d = (deg + 180.0) % 360.0;
		return (d < 0 ? d + 360.0 : d) - 180.0;
	}

	/** The horizontal vector (x, z) turned so its {@link #yawOf} grows by deg. */
	public static double[] rotYaw(double x, double z, double deg) {
		double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
		return new double[] {x * c - z * s, x * s + z * c};
	}

	public static boolean taut(double chord, double length) {
		return chord >= length - SLACK;
	}

	/**
	 * Does a player grab this rope: within GRAB, feet not below {@code minFeetY}, and on the ground walking at it (facing
	 * within 60 deg) with the rope at chest height ({@link #ropeY}; not the low end of a sling on a deck), or in the air
	 * with it at knee height or higher. Jump: up first, then the air rule.
	 */
	public static boolean grab(double dist, boolean onGround, boolean forward, double faceCos, double ropeY, double feetY,
			double minFeetY) {
		if (!(dist <= GRAB) || !(feetY >= minFeetY)) {
			return false;
		}
		return onGround ? forward && faceCos >= FACE_COS && ropeY >= feetY + CHEST - CHEST_TOL : ropeY >= feetY + KNEE;
	}

	/** minFeetY for {@link #grab}: a hoist rope's bottom (the hook's top) minus FOOT_UNDER; a sling: none. */
	public static double minFeet(boolean hoist, double bottomY) {
		return hoist ? bottomY - FOOT_UNDER : Double.NEGATIVE_INFINITY;
	}

	/** The horizontal move pulling an offset (ox, oz) from the rope back to at most HOLD: {dx, dz}. */
	public static double[] hold(double ox, double oz) {
		double l = Math.sqrt(ox * ox + oz * oz);
		if (l <= HOLD || l < 1e-9) {
			return new double[] {0.0, 0.0};
		}
		double k = HOLD / l - 1.0;
		return new double[] {ox * k, oz * k};
	}

	// ---- vectors ---------------------------------------------------------------------------------------------------------

	static double[] sub(double[] a, double[] b) {
		return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	static double[] lerp(double[] a, double[] b, double t) {
		return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
	}

	static double dist2(double[] a, double[] b) {
		double[] d = sub(a, b);
		return dot(d, d);
	}

	static double clamp(double v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}
}
