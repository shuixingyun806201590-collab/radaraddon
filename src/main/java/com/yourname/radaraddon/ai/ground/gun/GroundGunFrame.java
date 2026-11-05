package com.yourname.radaraddon.ai.ground.gun;

/**
 * GV-3 frame math for the ground gunnery. Pure (no MC / VS / Create imports) so the offline closed loop runs the same code.
 * <p>
 * Quaternions are {@code {x, y, z, w}} and rotate ship-local (shipyard axes) into world (VS {@code shipToWorldRotation}).
 * Angles use the MC / TAOV convention of the turret controllers: yaw = atan2(-x, z) in degrees (0 = +z, growing to the
 * right when looking along it), pitch = elevation above the local horizontal, up positive. Top-level class.
 */
public final class GroundGunFrame {
	/** A turret position this far from the ship centre is not a world point (TK-001: shipyard coordinates are ~±2.8e7). */
	public static final double MAX_FROM_SHIP = 96.0;
	static final double SHIPYARD_ABS = 1.0e6;

	private GroundGunFrame() {}

	public static double[] rotate(double[] q, double[] v) {
		double qx = q[0], qy = q[1], qz = q[2], qw = q[3];
		// v' = v + 2w(q×v) + 2 q×(q×v)
		double tx = 2.0 * (qy * v[2] - qz * v[1]);
		double ty = 2.0 * (qz * v[0] - qx * v[2]);
		double tz = 2.0 * (qx * v[1] - qy * v[0]);
		return new double[] {v[0] + qw * tx + (qy * tz - qz * ty), v[1] + qw * ty + (qz * tx - qx * tz),
				v[2] + qw * tz + (qx * ty - qy * tx)};
	}

	/** World -> ship-local (conjugate rotation; q is unit). */
	public static double[] inverseRotate(double[] q, double[] v) {
		return rotate(new double[] {-q[0], -q[1], -q[2], q[3]}, v);
	}

	public static double[] multiply(double[] a, double[] b) {
		return new double[] {
				a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
				a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
				a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
				a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]};
	}

	/** Orientation {@code dt} seconds ahead with a constant world-frame angular velocity: exp(ω dt) ⊗ q. */
	public static double[] predict(double[] q, double[] omegaWorld, double dt) {
		double wx = omegaWorld[0] * dt, wy = omegaWorld[1] * dt, wz = omegaWorld[2] * dt;
		double ang = Math.sqrt(wx * wx + wy * wy + wz * wz);
		if (ang < 1.0e-12) {
			return q.clone();
		}
		double s = Math.sin(ang / 2.0) / ang;
		double[] r = multiply(new double[] {wx * s, wy * s, wz * s, Math.cos(ang / 2.0)}, q);
		double n = Math.sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2] + r[3] * r[3]);
		return new double[] {r[0] / n, r[1] / n, r[2] / n, r[3] / n};
	}

	public static double yawDeg(double[] d) {
		return Math.toDegrees(Math.atan2(-d[0], d[2]));
	}

	public static double pitchDeg(double[] d) {
		return Math.toDegrees(Math.atan2(d[1], Math.sqrt(d[0] * d[0] + d[2] * d[2])));
	}

	/** Same as FireControlSolver.aimDirection. */
	public static double[] dir(double yawDeg, double pitchDeg) {
		double y = Math.toRadians(yawDeg), p = Math.toRadians(pitchDeg);
		double c = Math.cos(p);
		return new double[] {-Math.sin(y) * c, Math.sin(p), Math.cos(y) * c};
	}

	public static double wrap(double deg) {
		double d = deg % 360.0;
		if (d >= 180.0) {
			d -= 360.0;
		} else if (d < -180.0) {
			d += 360.0;
		}
		return d;
	}

	public static double angleDeg(double[] a, double[] b) {
		double la = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
		double lb = Math.sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2]);
		if (la < 1.0e-12 || lb < 1.0e-12) {
			return 180.0;
		}
		double c = (a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / (la * lb);
		// atan2 keeps resolution at small angles (acos loses it near 1)
		double cx = a[1] * b[2] - a[2] * b[1], cy = a[2] * b[0] - a[0] * b[2], cz = a[0] * b[1] - a[1] * b[0];
		double s = Math.sqrt(cx * cx + cy * cy + cz * cz) / (la * lb);
		return Math.toDegrees(Math.atan2(s, c));
	}

	/**
	 * World aim direction -> ship-frame yaw / pitch for the turret, using the hull orientation {@code lead} seconds ahead
	 * (the TEL applies a command on its next block-entity tick, when the hull has moved on by one tick).
	 */
	public static double[] localAim(double[] q, double[] omegaWorld, double lead, double[] worldDir) {
		double[] local = inverseRotate(predict(q, omegaWorld, lead), worldDir);
		return new double[] {yawDeg(local), pitchDeg(local)};
	}

	/** TK-001 guard: a point handed to the solver must be in the world, near its ship, never a shipyard coordinate. */
	public static boolean plausibleWorld(double[] p, double[] shipWorld) {
		if (p == null || shipWorld == null) {
			return false;
		}
		for (int i = 0; i < 3; i++) {
			if (!Double.isFinite(p[i]) || Math.abs(p[i]) > SHIPYARD_ABS && Math.abs(shipWorld[i]) <= SHIPYARD_ABS) {
				return false;
			}
		}
		double dx = p[0] - shipWorld[0], dy = p[1] - shipWorld[1], dz = p[2] - shipWorld[2];
		return dx * dx + dy * dy + dz * dz <= MAX_FROM_SHIP * MAX_FROM_SHIP;
	}

	public static double[] add(double[] a, double[] b, double s) {
		return new double[] {a[0] + b[0] * s, a[1] + b[1] * s, a[2] + b[2] * s};
	}

	public static double length(double[] a) {
		return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
	}
}
