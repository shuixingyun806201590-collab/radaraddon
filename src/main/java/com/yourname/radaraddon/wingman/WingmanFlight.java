package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.carrier.CarrierConfig;
import com.yourname.radaraddon.carrier.CarrierSteer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 僚机协调转弯。算法对齐 {@link CarrierSteer}，不依赖 {@code CarrierSimPlane}。
 */
public final class WingmanFlight {

	public static final double CRUISE_BPT = 0.70;
	public static final double ORBIT_BPT = 0.52;
	public static final double RTB_BPT = 0.62;
	public static final double HOLD_BPT = 0.36;
	public static final double APPROACH_BPT = 0.28;
	public static final double LAUNCH_BPT = 0.28;
	public static final double ACCEL = 0.12;

	public static final double TURN_R_CRUISE = 12.0;
	public static final double TURN_R_ORBIT = 22.0;
	public static final double TURN_R_LAND = 14.0;
	public static final double TURN_R_HOLD = 8.0;

	public static final float MAX_BANK = 32f;
	public static final float BANK_RATE = 6.0f;
	public static final float BANK_ERR_GAIN = 1.65f;
	public static final float PITCH_RATE = 3.2f;
	public static final float PITCH_MAX = 26f;
	public static final float RTB_PITCH_MAX = 32f;
	public static final float LAUNCH_PITCH = 12f;
	public static final float NOSE_RATE = 7.5f;
	public static final float SIDESLIP_MAX = 6f;
	public static final double ALT_HOLD_BAND = 3.0;
	public static final double SLOT_MATCH_HORIZ = 8.0;
	public static final double SLOT_CATCH_HORIZ = 12.0;
	public static final double LOYAL_FAR_HORIZ = 80.0;
	public static final double LOYAL_IN_HORIZ = 24.0;
	public static final double LOYAL_NEAR_HORIZ = 6.0;
	/** 圆周定坡用 g（格/tick²），让 0.5 bpt / R22 能压出可见坡度。 */
	private static final double BANK_G = 0.028;

	private WingmanFlight() {}

	public static void chase(LoyalWingmanEntity e, Vec3 aim, double cruise, double turnR, float pitchCap) {
		chase(e, aim, cruise, turnR, pitchCap, Float.NaN, false);
	}

	/**
	 * @param leadYaw 槽内/盘旋切向航向；非有限则按水平目标点
	 * @param lockOrbitBank 入盘后锁协调坡度，不再追切点胡萝卜
	 */
	public static void chase(LoyalWingmanEntity e, Vec3 aim, double cruise, double turnR, float pitchCap,
							 float leadYaw, boolean lockOrbitBank) {
		if (e == null || aim == null) return;
		Vec3 here = e.position();
		double dx = aim.x - here.x;
		double dz = aim.z - here.z;
		double dy = aim.y - here.y;
		double horiz = Math.hypot(dx, dz);

		float wantCourse;
		if (lockOrbitBank && Float.isFinite(leadYaw)) {
			wantCourse = leadYaw;
		} else if (Float.isFinite(leadYaw) && horiz < SLOT_MATCH_HORIZ) {
			wantCourse = leadYaw;
		} else if (horiz < 1.0e-4) {
			wantCourse = e.course;
		} else {
			wantCourse = CarrierSteer.yawFromDir(dx, dz);
		}

		float wantPitch;
		boolean ils = e.getMode() == WingmanMode.RTB && (e.approach == WingmanApproachPhase.GLIDE
				|| e.approach == WingmanApproachPhase.LAND);
		if (!ils && Math.abs(dy) < ALT_HOLD_BAND) {
			wantPitch = 0f;
		} else if (Math.abs(dy) > ALT_HOLD_BAND) {
			wantPitch = (float) (Mth.atan2(dy, Math.max(horiz, 8.0)) * (180.0 / Math.PI));
		} else if (horiz < 1.0e-4) {
			wantPitch = 0f;
		} else {
			wantPitch = (float) (Mth.atan2(dy, Math.max(horiz, 6.0)) * (180.0 / Math.PI));
		}
		wantPitch = Mth.clamp(wantPitch, -pitchCap, pitchCap);
		if (e.getMode() == WingmanMode.RTB && (e.approach == WingmanApproachPhase.GLIDE
				|| e.approach == WingmanApproachPhase.LAND)) {
			wantPitch = Mth.clamp(wantPitch, -pitchCap, 6f);
		}

		float err = CarrierSteer.shortestDeltaYaw(e.course, wantCourse);
		float bankLimit = MAX_BANK;
		if (e.podProfile() == WingmanPodProfile.LOYAL && e.getMode() == WingmanMode.FOLLOW
				&& e.lockShipId != 0L) {
			bankLimit = 16f;
		}
		float wantBank;
		if (lockOrbitBank) {
			double v = Math.max(0.28, cruise);
			double r = Math.max(8.0, turnR);
			float mag = (float) Math.toDegrees(Math.atan(v * v / (BANK_G * r)));
			mag = Mth.clamp(mag, 12f, bankLimit);
			wantBank = WingmanOrbit.CCW ? mag : -mag;
		} else {
			wantBank = Mth.clamp(err * BANK_ERR_GAIN, -bankLimit, bankLimit);
			if (Math.abs(err) < 1.2f || horiz < 3.0) {
				wantBank = Mth.lerp(0.4f, wantBank, 0f);
			}
		}
		e.prevBank = e.bank;
		e.bank = CarrierSteer.stepToward(e.bank, wantBank, BANK_RATE);

		float maxRate = CarrierSteer.courseRateFromRadius(Math.max(0.22, cruise), turnR);
		float bankFrac = Mth.clamp(e.bank / bankLimit, -1.25f, 1.25f);
		float step = maxRate * bankFrac;
		if (lockOrbitBank) {
			step = CarrierSteer.shortestDeltaYaw(e.course, wantCourse);
			float cap = maxRate * 1.35f;
			if (Math.abs(step) > cap) step = Math.signum(step) * cap;
		} else if (Math.signum(step) == Math.signum(err) || Math.abs(err) < 0.8f) {
			if (Math.abs(step) > Math.abs(err)) step = err;
		} else {
			step *= 0.2f;
		}
		e.course = Mth.wrapDegrees(e.course + step);

		float nose = CarrierSteer.stepYaw(e.yaw, e.course, NOSE_RATE);
		float slip = CarrierSteer.shortestDeltaYaw(e.course, nose);
		if (Math.abs(slip) > SIDESLIP_MAX) {
			nose = Mth.wrapDegrees(e.course + Math.signum(slip) * SIDESLIP_MAX);
		}
		e.prevYaw = e.yaw;
		e.prevPitch = e.pitch;
		e.yaw = nose;
		e.pitch = CarrierSteer.stepToward(e.pitch, wantPitch, PITCH_RATE);

		double speed = cruise;
		WingmanMode mode = e.getMode();
		double accel = ACCEL;
		if (e.podProfile() == WingmanPodProfile.LOYAL && mode == WingmanMode.FOLLOW && e.lockShipId != 0L) {
			accel = horiz > 40.0 ? 0.08 : 0.045;
			float t = (float) Mth.clamp((horiz - 12.0) / 70.0, 0.0, 1.0);
			speed = cruise * Mth.lerp(t, 0.92, 1.18);
			Vec3 curNow = e.getDeltaMovement();
			if (horiz > 1.0) {
				double approach = (curNow.x * dx + curNow.z * dz) / horiz;
				if (horiz < 40.0 && approach > cruise * 0.50) {
					speed = Math.min(speed, cruise * 0.82);
				}
			}
		} else if (mode == WingmanMode.FOLLOW || mode == WingmanMode.GPS) {
			boolean shipChase = e.lockShipId != 0L && e.loyalLeadVelBpt().horizontalDistance() > 0.06;
			accel = shipChase ? 0.045 : 0.05;
			if (shipChase) {
				speed = cruise;
			} else if (horiz > SLOT_CATCH_HORIZ) {
				speed = cruise * 1.15;
			} else if (horiz < SLOT_MATCH_HORIZ) {
				speed = cruise * 0.55;
			} else {
				float t = (float) ((horiz - SLOT_MATCH_HORIZ) / (SLOT_CATCH_HORIZ - SLOT_MATCH_HORIZ));
				speed = cruise * Mth.lerp(t, 0.55, 1.15);
			}
		} else if (mode == WingmanMode.RTB) {
			double shipBpt = e.homeLeadVelBpt().horizontalDistance();
			if (shipBpt > 0.06) {
				accel = horiz > 24.0 ? 0.055 : 0.038;
			}
			if (e.approach == WingmanApproachPhase.GLIDE || e.approach == WingmanApproachPhase.LAND) {
				if (shipBpt > 0.06) {
					speed = Math.max(cruise * Mth.clamp(horiz / 10.0, 0.55, 1.0), shipBpt * 0.98);
				} else {
					speed = cruise * Mth.clamp(horiz / 10.0, 0.35, 1.0);
				}
			}
		} else if (mode == WingmanMode.HOLD) {
			speed = cruise;
		}
		double bleed = Math.abs(step) * CarrierConfig.TURN_BLEED;
		if (bleed > 0) {
			speed = Math.max(0.18, speed - bleed);
		}

		Vec3 noseDir = fromYawPitch(e.yaw, e.pitch);
		Vec3 wantVel = noseDir.scale(speed);
		Vec3 cur = e.getDeltaMovement();
		e.setContraptionMotion(new Vec3(
				Mth.lerp(accel, cur.x, wantVel.x),
				Mth.lerp(accel, cur.y, wantVel.y),
				Mth.lerp(accel, cur.z, wantVel.z)));
	}

	public static void climbOut(LoyalWingmanEntity e, float yaw, float pitchDeg, double speed) {
		if (e == null) return;
		e.prevBank = e.bank;
		e.bank = CarrierSteer.stepToward(e.bank, 0f, BANK_RATE);
		e.course = yaw;
		e.prevYaw = e.yaw;
		e.prevPitch = e.pitch;
		e.yaw = CarrierSteer.stepYaw(e.yaw, yaw, NOSE_RATE);
		e.pitch = CarrierSteer.stepToward(e.pitch, pitchDeg, PITCH_RATE);
		Vec3 wantVel = fromYawPitch(e.yaw, e.pitch).scale(speed);
		Vec3 cur = e.getDeltaMovement();
		e.setContraptionMotion(new Vec3(
				Mth.lerp(ACCEL, cur.x, wantVel.x),
				Mth.lerp(ACCEL, cur.y, wantVel.y),
				Mth.lerp(ACCEL, cur.z, wantVel.z)));
	}

	public static float pitchOf(Vec3 dir) {
		double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
		return (float) (Mth.atan2(dir.y, horiz) * (180.0 / Math.PI));
	}

	public static Vec3 fromYawPitch(float yawDeg, float pitchDeg) {
		float yaw = yawDeg * ((float) Math.PI / 180f);
		float pitch = pitchDeg * ((float) Math.PI / 180f);
		float cy = Mth.cos(yaw);
		float sy = Mth.sin(yaw);
		float cp = Mth.cos(pitch);
		float sp = Mth.sin(pitch);
		return new Vec3(-sy * cp, sp, cy * cp);
	}
}
