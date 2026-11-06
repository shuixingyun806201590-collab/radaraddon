package com.yourname.radaraddon.crane.rig;

import com.yourname.radaraddon.crane.TelescopicBoomMath;
import com.yourname.radaraddon.ordnance.KineticDriveMath;

/**
 * RIG-3 (PL-013 flat crane): Create shaft speed into joint commands, server. Pure (no game classes), offline-tested
 * (tools/ai/test_crane_rig_drive.py). Four sources, one per joint kind (CraneRigLayout ROOT, LUFF, SLIDE, HOIST): the
 * crane base's own back shaft and turret-channel drives feed the slew, the other drive channels feed their joints.
 * <ul>
 *   <li>rates as Create (KineticDriveMath): a linear joint like a piston / rope pulley, 20/512 blocks/s per RPM up to 8;
 *       a turn (slew, luff) geared down to {@link #TURN_RATIO} of a bearing, at most {@link #TURN_MAX} deg/s (RIG-8, user
 *       11-05: "一点点转速就超级快" - a hand crank's 32 RPM was 180 deg/s);</li>
 *   <li>positive = up / out / haul in (rope shorter); the slew turns like a bearing on the same shaft, about the positive
 *       axis, so against the base's facing when that faces a negative direction ({@code axisSign});</li>
 *   <li>0 RPM holds where it is; a joint at its limit stops there;</li>
 *   <li>{@link #apply} is idempotent: the same speed again changes nothing (so no packet), except an unlimited slew with
 *       less than {@link #RENEW_BELOW} degrees left, whose target is then carried on {@link #TURN_AHEAD} degrees.</li>
 *   <li>GAN-2: a gantry's travel is driven by the root's source (the gantry base's own back shaft, the drive block's turret
 *       channel), at most {@link CraneRigServo#TRAVEL_MAX} blocks/s; positive = away from the base, signed by the base's
 *       facing as the slew is ({@code axisSign}: a motor behind the base, pointing in, set positive drives it forward).</li>
 *   <li>GAN-1: a trolley is driven by the slide's source (the base's left face, the drive block's boom channel), at
 *       most {@link CraneRigServo#TROLLEY_MAX} blocks/s; positive = toward the trolley block's facing.</li>
 * </ul>
 * Top-level class.
 */
public final class CraneRigDrive {

	/** Drive sources: one per joint kind. */
	public static final int SOURCES = 4;
	/** RIG-8: a turn at 1/8 of a bearing's rate (0.75 deg/s per RPM), at most 30 deg/s (user's choice, 11-05). */
	public static final double TURN_RATIO = 1.0 / 8.0, TURN_MAX = 30.0;
	/** Unlimited slew: target this far ahead, carried on when less than RENEW_BELOW is left (degrees). */
	public static final double TURN_AHEAD = 3600.0, RENEW_BELOW = 360.0;

	private CraneRigDrive() {}

	/** Two speeds for one source in one tick: the larger |RPM|; equal |RPM|, the positive one. Order-free. */
	public static float pick(float a, float b) {
		float aa = Math.abs(a), ab = Math.abs(b);
		if (aa != ab) {
			return aa > ab ? a : b;
		}
		return Math.max(a, b);
	}

	/** Joint speed for a shaft speed (deg/s or blocks/s, unsigned): a geared-down bearing turn, a piston's slide. */
	public static double rate(int kind, float rpm) {
		double r = CraneRigServo.angular(kind) ? Math.min(TURN_MAX, KineticDriveMath.degPerSecond(rpm, Float.MAX_VALUE) * TURN_RATIO)
				: KineticDriveMath.blocksPerSecond(rpm, TelescopicBoomMath.MAX_SLEW);
		if (kind == CraneRigLayout.TRAVEL) {
			r = Math.min(CraneRigServo.TRAVEL_MAX, r); // GAN-2: the gantry at most TRAVEL_MAX (user 11-05: 2 blocks/s)
		}
		// GAN-1: a trolley at most TROLLEY_MAX (user 11-05: 4 blocks/s)
		return kind == CraneRigLayout.TROLLEY ? Math.min(CraneRigServo.TROLLEY_MAX, r) : r;
	}

	/** GAN-1: the drive source of a joint kind - a trolley shares the slide's; every other kind is its own source. */
	public static int source(int kind) {
		if (kind == CraneRigLayout.TRAVEL) {
			return CraneRigLayout.ROOT; // GAN-2: the gantry base's own shaft
		}
		return kind == CraneRigLayout.TROLLEY ? CraneRigLayout.SLIDE : kind;
	}

	/** Commands every joint driven by {@code kind}'s source for {@code rpm}; true when anything changed (the caller then syncs). */
	public static boolean apply(CraneRigServo s, int kind, float rpm, int axisSign) {
		boolean changed = false;
		for (int i = 0; i < s.size(); i++) {
			if (source(s.kind(i)) == kind) {
				changed |= applyOne(s, i, rpm, axisSign);
			}
		}
		return changed;
	}

	static boolean applyOne(CraneRigServo s, int i, float rpm, int axisSign) {
		int dir = KineticDriveMath.direction(rpm);
		double value = s.value(i);
		if (dir == 0) {
			if (s.target(i) == value) {
				return false;
			}
			s.setTarget(i, value);
			return true;
		}
		int kind = s.kind(i);
		double target;
		if (kind == CraneRigLayout.HOIST) {
			target = dir > 0 ? s.min(i) : s.max(i);
		} else if (kind == CraneRigLayout.ROOT) {
			int d = dir * (axisSign < 0 ? -1 : 1);
			if (s.wraps(i)) {
				double t = s.target(i);
				boolean ahead = d > 0 ? t - value >= RENEW_BELOW : value - t >= RENEW_BELOW;
				target = ahead ? t : value + d * TURN_AHEAD;
			} else {
				target = d > 0 ? s.max(i) : s.min(i);
			}
		} else if (kind == CraneRigLayout.TRAVEL) {
			// GAN-2: forward (away from the base) signed by the base's facing, as the slew
			target = dir * (axisSign < 0 ? -1 : 1) > 0 ? s.max(i) : s.min(i);
		} else {
			target = dir > 0 ? s.max(i) : s.min(i);
		}
		double speed = s.clampSpeed(i, rate(kind, rpm));
		boolean changed = false;
		if (s.speed(i) != speed) {
			s.setSpeed(i, speed);
			changed = true;
		}
		if (s.target(i) != target) {
			s.setTarget(i, target);
			changed = true;
		}
		return changed;
	}
}
