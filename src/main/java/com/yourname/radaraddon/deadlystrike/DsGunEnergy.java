package com.yourname.radaraddon.deadlystrike;

import net.minecraft.world.phys.Vec3;

/**
 * 机炮格斗油门：加力/军用/收油 + 比能。顶层类，勿写内部类型。
 */
public final class DsGunEnergy {

	public static final int AB = 1;
	public static final int MIL = 0;
	public static final int IDLE = -1;
	public static final int CHAFF = 50;

	private DsGunEnergy() {
	}

	public static int pick(int tactic, double range, double noseDot, double energy, double agl) {
		if (agl < 28.0) {
			return AB;
		}
		if (energy < 0.22) {
			return AB;
		}
		if (tactic == DsGunBfm.EXTEND) {
			return AB;
		}
		if (tactic == DsGunBfm.LEAD && noseDot > 0.72 && range < 130.0) {
			return MIL;
		}
		if (tactic == DsGunBfm.YOYO || tactic == DsGunBfm.OFFSET
				|| tactic == DsGunBfm.BREAK || tactic == DsGunBfm.REVERSE) {
			return energy > 0.38 ? IDLE : MIL;
		}
		if (tactic == DsGunBfm.LAG && range < 80.0) {
			return energy > 0.40 ? IDLE : MIL;
		}
		if (range > 90.0) {
			return AB;
		}
		return MIL;
	}

	public static double tick(double energy, int power, int idleStreak) {
		double e = energy;
		if (power == AB) {
			e += 0.0035;
		} else if (power == IDLE) {
			e -= 0.0055;
			if (idleStreak > 40) {
				e -= 0.008;
			}
		} else {
			e += 0.0018;
		}
		if (e > 1.0) {
			e = 1.0;
		}
		if (e < 0.0) {
			e = 0.0;
		}
		return e;
	}

	public static double speedMul(int power, double energy) {
		double p = power == AB ? 1.50 : (power == IDLE ? 0.70 : 1.00);
		double e = energy < 0.0 ? 0.0 : (energy > 1.0 ? 1.0 : energy);
		return p * (0.55 + 0.45 * e);
	}

	public static double turnMul(int power, double energy) {
		double t = power == AB ? 0.55 : 1.00;
		double e = energy < 0.0 ? 0.0 : (energy > 1.0 ? 1.0 : energy);
		return t * (0.50 + 0.50 * e);
	}

	public static Vec3 blendHeading(Vec3 nose, double hx, double hz, double turnMul) {
		double nx = 0.0;
		double nz = 1.0;
		if (nose != null) {
			double nh = Math.hypot(nose.x, nose.z);
			if (nh > 1.0e-4) {
				nx = nose.x / nh;
				nz = nose.z / nh;
			}
		}
		double hh = Math.hypot(hx, hz);
		if (hh < 1.0e-4) {
			return new Vec3(nx, 0.0, nz);
		}
		double wx = hx / hh;
		double wz = hz / hh;
		double tm = turnMul;
		if (tm < 0.20) {
			tm = 0.20;
		}
		if (tm > 1.00) {
			tm = 1.00;
		}
		return new Vec3(nx + (wx - nx) * tm, 0.0, nz + (wz - nz) * tm);
	}

	public static String name(int power) {
		if (power == AB) {
			return "AB";
		}
		if (power == IDLE) {
			return "IDLE";
		}
		return "MIL";
	}
}
