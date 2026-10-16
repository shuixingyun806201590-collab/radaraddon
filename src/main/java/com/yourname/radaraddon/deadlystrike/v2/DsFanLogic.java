package com.yourname.radaraddon.deadlystrike.v2;

/**
 * Shared fan station: ordinal 0..n-1 around a target bearing. Pure geometry, not saved.
 */
public final class DsFanLogic {
	public static final double SPAN_DEG = 90;
	public static final double TOLERANCE_DEG = 12;

	private DsFanLogic() {
	}

	/**
	 * Fan stations belong to the torpedo run. Only a module that binds a torpedo or reads fan_bearing_ok is
	 * steered off the target bearing; face/engage/fly_to_target of gun, AGM and other modules stay pointed at it.
	 */
	public static boolean wanted(DsBrainSpec spec, String instanceId) {
		DsModuleInstance inst = spec == null || instanceId == null ? null : spec.instance(instanceId);
		if (inst == null) {
			return false;
		}
		if (inst.weapon != null && DsWeaponBinding.TORPEDO.equals(inst.weapon.weaponGroup)) {
			return true;
		}
		return inst.blockText != null && inst.blockText.contains("fan_bearing_ok");
	}

	public static double offsetDeg(int ordinal, int n, double spanDeg) {
		if (n <= 1) {
			return 0;
		}
		double span = Double.isFinite(spanDeg) && spanDeg > 0 ? spanDeg : SPAN_DEG;
		int index = Math.max(0, ordinal);
		return (index - (n - 1) / 2.0) * (span / Math.max(n - 1, 1));
	}

	public static boolean bearingOk(double noseX, double noseZ, double toX, double toZ, int ordinal, int n,
			double spanDeg) {
		double dist = Math.hypot(toX, toZ);
		double nl = Math.hypot(noseX, noseZ);
		if (dist < 1.0e-4 || nl < 1.0e-6) {
			return false;
		}
		double want = Math.toDegrees(Math.atan2(toZ, toX)) + offsetDeg(ordinal, n, spanDeg);
		double have = Math.toDegrees(Math.atan2(noseZ, noseX));
		return Math.abs(wrapDeg(have - want)) <= TOLERANCE_DEG;
	}

	public static double aimX(double ox, double oz, double tx, double tz, int ordinal, int n, double spanDeg) {
		double[] p = aim(ox, oz, tx, 0, tz, ordinal, n, spanDeg);
		return p[0];
	}

	public static double[] aim(double ox, double oy, double oz, double tx, double ty, double tz, int ordinal, int n,
			double spanDeg) {
		return aim(ox, oz, tx, ty, tz, ordinal, n, spanDeg);
	}

	public static double[] aim(double ox, double oz, double tx, double ty, double tz, int ordinal, int n,
			double spanDeg) {
		double dx = tx - ox;
		double dz = tz - oz;
		double dist = Math.hypot(dx, dz);
		double off = offsetDeg(ordinal, n, spanDeg);
		if (dist < 1.0e-4 || Math.abs(off) < 1.0e-6) {
			return new double[] {tx, ty, tz};
		}
		double bear = Math.atan2(dz, dx);
		double rad = Math.toRadians(off);
		double lateral = dist * Math.tan(rad);
		if (!Double.isFinite(lateral)) {
			return new double[] {tx, ty, tz};
		}
		double px = -Math.sin(bear);
		double pz = Math.cos(bear);
		return new double[] {tx + px * lateral, ty, tz + pz * lateral};
	}

	public static double wrapDeg(double deg) {
		double w = deg % 360.0;
		if (w > 180) {
			w -= 360;
		}
		if (w < -180) {
			w += 360;
		}
		return w;
	}
}
