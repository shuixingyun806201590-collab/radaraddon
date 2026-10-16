package com.yourname.radaraddon.deadlystrike.v2;

/**
 * Pure geometry for J1. Rear hemisphere + pointed-at; no missile NBT, no omniscient tables.
 */
public final class DsJointLogic {
	public static final double BITE_RANGE = 400;

	private DsJointLogic() {
	}

	public static boolean bitten(double ox, double oy, double oz, double nfx, double nfy, double nfz,
			double ex, double ey, double ez, double enx, double eny, double enz, double limit) {
		double dx = ex - ox;
		double dy = ey - oy;
		double dz = ez - oz;
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (!Double.isFinite(dist) || dist < 1.0e-4 || dist > limit) {
			return false;
		}
		if (dot(nfx, nfy, nfz, dx, dy, dz) >= 0) {
			return false;
		}
		double mx = ox - ex;
		double my = oy - ey;
		double mz = oz - ez;
		double nl = Math.sqrt(enx * enx + eny * eny + enz * enz);
		double ml = dist;
		if (nl < 1.0e-6 || ml < 1.0e-6) {
			return false;
		}
		return (enx * mx + eny * my + enz * mz) / (nl * ml) >= 0.5;
	}

	private static double dot(double ax, double ay, double az, double bx, double by, double bz) {
		double al = Math.sqrt(ax * ax + ay * ay + az * az);
		double bl = Math.sqrt(bx * bx + by * by + bz * bz);
		if (al < 1.0e-6 || bl < 1.0e-6) {
			return 1;
		}
		return (ax * bx + ay * by + az * bz) / (al * bl);
	}
}
