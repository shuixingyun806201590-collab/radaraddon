package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigLayout;
import com.yourname.radaraddon.crane.rig.CraneRigServo;

/**
 * LIMB-1 joint table: two servo rows per joint (row 2j = pitch, 2j + 1 = yaw, degrees) in the flat crane's servo
 * ({@link CraneRigServo}: server-authoritative values, targets, speeds and limits; the client follows the server's
 * progress with CraneRigFollow, RIG-S2). Rows are of the crane's slew kind with finite limits (never wrapping), so the
 * servo moves them at {@link CraneRigServo#ROOT_SPEED} by default, clamped to the joint limits.
 * <p>
 * Redstone on the base (prototype controls, user 11-16 has not chosen controls yet): top face bends every joint up,
 * back / bottom face bends it down, {@link #CURL_PER_JOINT} at strength 15; the base's left / right face turns every
 * joint that way, {@link LimbKinematics#YAW_MAX} at 15. Pure (no game classes). Top-level class.
 */
public final class LimbJoints {
	/** Bend per joint at full redstone (three joints: a finger curled half way round). */
	public static final double CURL_PER_JOINT = 60.0;
	/**
	 * LIMB-3 R2: a limb joint's top speed (deg/s; the crane's servo stops at 180). R3: 600 - over the walk plan's
	 * {@link #PLAN_SPEED}, room for what the ground asks on top of the gait (lifting over an obstacle, a foot link going
	 * upright; offline on terrain variants 95% through at 600, 91% at 500, 76% at 400 with the R3 posture). A walk's
	 * servos run at this ({@link #servoSpeed}); R3b the sprint up to {@link #SERVO_SPRINT}.
	 */
	public static final double SPEED_MAX = 600.0;
	/**
	 * R3b (user 11-17 「他最快必须跑到80km/h」): the joints of a full sprint, planned / servo (deg/s) - a 2/2/2 leg at
	 * 23 m/s (stride 0.75 of the leg, duty 0.5, a 0.38 s cycle, LimbGait#sprint) plans 1600. The servo table's cap
	 * ({@link #fresh}) is SERVO_SPRINT; walks below the sprint keep {@link #SPEED_MAX}.
	 */
	public static final double PLAN_SPRINT = 1600.0, SERVO_SPRINT = 2000.0;
	/**
	 * LIMB-3 R2/R3: the joint speed (deg/s) a walk is planned for (LimbGait#JOINT_TICK_MAX; a three-link leg at 5 m/s needs
	 * 400 with its foot under the hip - at 360 the plan stopped at 4.8 m/s; R3 with the foot out 360 makes 5.0, 330 4.83,
	 * offline) - below {@link #SPEED_MAX} so the servos keep up with the ground.
	 */
	public static final double PLAN_SPEED = 400.0;

	/** R3b: the joint speed (deg/s) a walk is planned for, {@code sprint} 0..1 of the way into the sprint (LimbGait#sprint). */
	public static double planSpeed(double sprint) {
		return PLAN_SPEED + (PLAN_SPRINT - PLAN_SPEED) * clamp01(sprint);
	}

	/** R3b: a walking joint's servo speed (deg/s), {@code sprint} 0..1 of the way into the sprint. */
	public static double servoSpeed(double sprint) {
		return SPEED_MAX + (SERVO_SPRINT - SPEED_MAX) * clamp01(sprint);
	}

	private static double clamp01(double x) {
		return Double.isFinite(x) ? Math.max(0.0, Math.min(1.0, x)) : 0.0;
	}

	private LimbJoints() {}

	/** R3e: a fresh table for these hinges at rest, each joint limited as its hinge (LimbKinematics#pitchLimit). */
	public static CraneRigServo fresh(int[][] hinges) {
		CraneRigServo s = fresh(hinges.length);
		limit(s, hinges);
		return s;
	}

	/** A fresh table for {@code joints} joints at rest, with the joint limits. */
	public static CraneRigServo fresh(int joints) {
		int[] kinds = new int[2 * joints];
		java.util.Arrays.fill(kinds, CraneRigLayout.ROOT);
		CraneRigServo s = new CraneRigServo(kinds, new int[0]);
		s.setAngleSpeedMax(SERVO_SPRINT);
		limit(s);
		return s;
	}

	/** Joint limits on every row (pitch ±PITCH_MAX, yaw ±YAW_MAX). */
	public static void limit(CraneRigServo s) {
		limit(s, null);
	}

	/** R3e: as {@link #limit(CraneRigServo)}, a wide-angle joint's pitch its own way (R3h: LimbKinematics#pitchMin / #pitchMax; {@code hinges} null: none wide). */
	public static void limit(CraneRigServo s, int[][] hinges) {
		for (int i = 0; i < s.size(); i++) {
			int j = i / 2;
			int[] h = hinges != null && j < hinges.length ? hinges[j] : null;
			if (i % 2 == 0) {
				s.setLimits(i, LimbKinematics.pitchMin(h), LimbKinematics.pitchMax(h));
			} else {
				s.setLimits(i, -LimbKinematics.yawLimit(h), LimbKinematics.yawLimit(h));
			}
		}
	}

	/** Pitch target of every joint from the base's top (up) and back / bottom (down) faces, 0..15 each. */
	public static double pitchFromRedstone(int up, int down) {
		return (clamp15(up) - clamp15(down)) / 15.0 * CURL_PER_JOINT;
	}

	/** Yaw target of every joint from the base's right / left faces, 0..15 each (positive = right). */
	public static double yawFromRedstone(int right, int left) {
		return (clamp15(right) - clamp15(left)) / 15.0 * LimbKinematics.YAW_MAX;
	}

	/** Sets every joint's targets to these (clamped by the servo). */
	public static void all(CraneRigServo s, double pitch, double yaw) {
		for (int j = 0; 2 * j + 1 < s.size(); j++) {
			s.setTarget(2 * j, pitch);
			s.setTarget(2 * j + 1, yaw);
		}
	}

	static int clamp15(int v) {
		return Math.max(0, Math.min(15, v));
	}
}
