package com.yourname.radaraddon.transition.rail;

import com.yourname.radaraddon.crane.rig.CraneRigMath;

/**
 * CVBG-RAIL-1 §3.4: poses of a carriage. Frames: carriage-local = the ship's shipyard frame translated so the ship's
 * slide rail block (the anchor) is local (0,0,0); a carriage pose is (E, q) with E = the entity position = the anchor
 * block's world min corner and q = local → world rotation about the anchor block centre, as CranePartEntity:
 * world(centre of local cell l) = E + 0.5 + q·l. Ship transform: world(p) = posInWorld + q·(p − posInShip) for a
 * shipyard point p (VS ShipTransform, posInShip = centre of mass; RAIL-1 §2.1 V1/V3). Quaternions {w,x,y,z}
 * ({@link CraneRigMath}). Pure; top-level class.
 */
public final class RailPose {

	/** Settling time (ticks) from the ship's pose onto the rail. */
	public static final int SETTLE_TICKS = 20;

	private RailPose() {}

	/** Rotation of k·90° about +Y. */
	public static double[] yaw(int k) {
		return CraneRigMath.axisAngle(0, 1, 0, 90.0 * Math.floorMod(k, 4));
	}

	/** Rotation angle (deg, 0..180) between two orientations. */
	public static double angle(double[] a, double[] b) {
		double dot = Math.abs(a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]);
		return Math.toDegrees(2.0 * Math.acos(Math.min(1.0, dot)));
	}

	/**
	 * The quarter turn k (0..3) that lays the ship's rail (local axis {@code localAxis}, 0 = X / 2 = Z) along the ground
	 * rail (world axis {@code railAxis}) and turns least from the ship's current orientation {@code q0}; equal turns
	 * (within 1e-9°) take the smaller k.
	 */
	public static int chooseK(double[] q0, int localAxis, int railAxis) {
		int best = -1;
		double bestAngle = Double.MAX_VALUE;
		for (int k = 0; k < 4; k++) {
			double[] q = yaw(k);
			double[] v = CraneRigMath.rotate(q, localAxis == 0 ? 1 : 0, 0, localAxis == 2 ? 1 : 0);
			double along = railAxis == 0 ? v[0] : v[2];
			if (Math.abs(Math.abs(along) - 1.0) > 1.0e-9) {
				continue;
			}
			double a = angle(q0, q);
			if (a < bestAngle - 1.0e-9) {
				bestAngle = a;
				best = k;
			}
		}
		return best;
	}

	/** Pitch of the rail (rise per block along +u of a {@code railAxis} line): +u tilted up toward +Y. */
	public static double[] pitch(int railAxis, double slope) {
		double deg = Math.toDegrees(Math.atan(slope));
		// rotating +u toward +Y is a turn about u × Y: +X → about +Z, +Z → about −X
		return railAxis == 0 ? CraneRigMath.axisAngle(0, 0, 1, deg) : CraneRigMath.axisAngle(-1, 0, 0, deg);
	}

	/** Carriage rotation on the rail: q = pitch · yaw(k). */
	public static double[] onRail(int k, int railAxis, double slope) {
		return CraneRigMath.normalize(CraneRigMath.mul(pitch(railAxis, slope), yaw(k)));
	}

	/** E on the rail: the anchor (the ship's rail block) sits on the rail top at {@code top}, half a block up along q. */
	public static double[] entityOnRail(double[] top, double[] q) {
		double[] up = CraneRigMath.rotate(q, 0, 0.5, 0);
		return new double[] {top[0] + up[0] - 0.5, top[1] + up[1] - 0.5, top[2] + up[2] - 0.5};
	}

	/** World centre of carriage-local cell (lx, ly, lz). */
	public static double[] carriageWorld(double[] e, double[] q, double lx, double ly, double lz) {
		double[] r = CraneRigMath.rotate(q, lx, ly, lz);
		return new double[] {e[0] + 0.5 + r[0], e[1] + 0.5 + r[1], e[2] + 0.5 + r[2]};
	}

	/** World point of a shipyard point p under a ship transform. */
	public static double[] shipWorld(double[] posInWorld, double[] q, double[] posInShip, double[] p) {
		double[] r = CraneRigMath.rotate(q, p[0] - posInShip[0], p[1] - posInShip[1], p[2] - posInShip[2]);
		return new double[] {posInWorld[0] + r[0], posInWorld[1] + r[1], posInWorld[2] + r[2]};
	}

	/** Install: E from the world centre of the ship's rail block. */
	public static double[] entityFromRailCentre(double[] railCentreWorld) {
		return new double[] {railCentreWorld[0] - 0.5, railCentreWorld[1] - 0.5, railCentreWorld[2] - 0.5};
	}

	/**
	 * Release: the new ship's positionInWorld so that every shipyard cell S0 + l lands where the carriage drew local cell
	 * l: E + 0.5 + q·(COM − S0 − 0.5).
	 */
	public static double[] releasePositionInWorld(double[] e, double[] q, double[] com, int[] s0) {
		double[] r = CraneRigMath.rotate(q, com[0] - s0[0] - 0.5, com[1] - s0[1] - 0.5, com[2] - s0[2] - 0.5);
		return new double[] {e[0] + 0.5 + r[0], e[1] + 0.5 + r[1], e[2] + 0.5 + r[2]};
	}

	/** Smoothstep 0..1. */
	public static double smooth(double t) {
		double c = Math.max(0.0, Math.min(1.0, t));
		return c * c * (3.0 - 2.0 * c);
	}

	/** Settling pose at fraction t: position smoothstep-lerped, rotation slerped. Returns {ex, ey, ez, w, x, y, z}. */
	public static double[] settle(double[] e0, double[] q0, double[] e1, double[] q1, double t) {
		double s = smooth(t);
		double[] q = CraneRigMath.slerp(q0, q1, s);
		return new double[] {e0[0] + (e1[0] - e0[0]) * s, e0[1] + (e1[1] - e0[1]) * s, e0[2] + (e1[2] - e0[2]) * s,
				q[0], q[1], q[2], q[3]};
	}

	/** Tilt (deg) of a ship: the angle between its up and the world's up. */
	public static double tilt(double[] q) {
		double[] up = CraneRigMath.rotate(q, 0, 1, 0);
		return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, up[1]))));
	}
}
