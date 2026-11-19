package com.yourname.radaraddon.limb.core;

import com.yourname.radaraddon.crane.rig.CraneRigMath;

/**
 * LIMB-7a: the walker's body at one moment: centre of mass (world) and where it is in the body frame, rotation body →
 * world ({w, x, y, z}, CraneRigMath), velocity and angular velocity (world), mass, world inertia and its inverse
 * (row-major 3 x 3). The physics step fills one from the ship as it is (no lag); the planner gets one a tick old. Plain
 * data and frame helpers. Pure. Top-level class.
 */
public final class CoreState {
	public final double[] p = new double[3], comB = new double[3], v = new double[3], w = new double[3];
	public double[] q = CraneRigMath.IDENTITY.clone();
	public double mass;
	public final double[] inertia = new double[9], invInertia = new double[9];

	public CoreState copy() {
		CoreState c = new CoreState();
		System.arraycopy(p, 0, c.p, 0, 3);
		System.arraycopy(comB, 0, c.comB, 0, 3);
		System.arraycopy(v, 0, c.v, 0, 3);
		System.arraycopy(w, 0, c.w, 0, 3);
		c.q = q.clone();
		c.mass = mass;
		System.arraycopy(inertia, 0, c.inertia, 0, 9);
		System.arraycopy(invInertia, 0, c.invInertia, 0, 9);
		return c;
	}

	/** A body-frame point in the world. */
	public double[] toWorld(double[] b) {
		double[] r = CraneRigMath.rotate(q, b[0] - comB[0], b[1] - comB[1], b[2] - comB[2]);
		return new double[] {p[0] + r[0], p[1] + r[1], p[2] + r[2]};
	}

	/** A world point in the body frame. */
	public double[] toBody(double[] x) {
		double[] r = CraneRigMath.unrotate(q, x[0] - p[0], x[1] - p[1], x[2] - p[2]);
		return new double[] {comB[0] + r[0], comB[1] + r[1], comB[2] + r[2]};
	}

	/** The body's up (world unit vector). */
	public double[] up() {
		return CraneRigMath.rotate(q, 0.0, 1.0, 0.0);
	}

	/** Tilt from upright (degrees). */
	public double tilt() {
		return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, up()[1]))));
	}

	/** Yaw (radians) of a body-frame horizontal direction {@code d} in the world: atan2 of its world x and z. */
	public double yawOf(double[] d) {
		double[] r = CraneRigMath.rotate(q, d[0], 0.0, d[2]);
		return Math.atan2(r[0], r[2]);
	}

	/** A body-frame direction in the world. */
	public double[] dirToWorld(double[] d) {
		return CraneRigMath.rotate(q, d[0], d[1], d[2]);
	}

	/** World inertia R I_body Rᵀ (and its inverse) from a diagonal body inertia. */
	public void setInertia(double ix, double iy, double iz) {
		double[] m = CraneRigMath.matrix(q);
		double[] d = {ix, iy, iz};
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 3; c++) {
				double a = 0.0, b = 0.0;
				for (int k = 0; k < 3; k++) {
					a += m[r * 3 + k] * d[k] * m[c * 3 + k];
					b += m[r * 3 + k] / d[k] * m[c * 3 + k];
				}
				inertia[r * 3 + c] = a;
				invInertia[r * 3 + c] = b;
			}
		}
	}

	/** {@code m} (row-major 3 x 3) times {@code x}. */
	/** LIMB-7b: the inertia from its world inverse {@code inv} (row major; the game's physics gives that): both kept. */
	public void setInverseInertiaWorld(double[] inv) {
		System.arraycopy(inv, 0, invInertia, 0, 9);
		double[] m = CoreForces.invert(inv);
		System.arraycopy(m, 0, inertia, 0, 9);
	}

	public static double[] mul(double[] m, double[] x) {
		return new double[] {m[0] * x[0] + m[1] * x[1] + m[2] * x[2], m[3] * x[0] + m[4] * x[1] + m[5] * x[2],
				m[6] * x[0] + m[7] * x[1] + m[8] * x[2]};
	}
}
