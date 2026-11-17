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
	 * LIMB-3 R2: a limb joint's top speed (deg/s; the crane's servo stops at 180): a fast walk swings the legs this fast
	 * (a three-link leg at 5 m/s needs 400: at 360 its plan stopped at 4.8 m/s, offline).
	 */
	public static final double SPEED_MAX = 400.0;

	private LimbJoints() {}

	/** A fresh table for {@code joints} joints at rest, with the joint limits. */
	public static CraneRigServo fresh(int joints) {
		int[] kinds = new int[2 * joints];
		java.util.Arrays.fill(kinds, CraneRigLayout.ROOT);
		CraneRigServo s = new CraneRigServo(kinds, new int[0]);
		s.setAngleSpeedMax(SPEED_MAX);
		limit(s);
		return s;
	}

	/** Joint limits on every row (pitch ±PITCH_MAX, yaw ±YAW_MAX). */
	public static void limit(CraneRigServo s) {
		for (int i = 0; i < s.size(); i++) {
			double lim = i % 2 == 0 ? LimbKinematics.PITCH_MAX : LimbKinematics.YAW_MAX;
			s.setLimits(i, -lim, lim);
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
