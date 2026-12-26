package com.yourname.radaraddon.limb.core;

import com.yourname.radaraddon.limb.LimbKinematics;
import com.yourname.radaraddon.limb.LimbLeg;

/**
 * LIMB-7a (PL-026, user 11-18 「重做核心」): one leg of the new core, in the walker's body frame (the ship's own block
 * coordinates). The leg only follows: given where its foot is to be, it finds the hip's yaw and the joints' pitches
 * ({@link #solve}) - nothing it does pushes the body (the hull controller puts the force at the planted feet). The yaw
 * swings the leg's plane about the hip's up axis (+ toward the leg's right), at most {@link #yawMax} (a hinge's ±20°;
 * with the root swivel of PL-026 U2 {@link #SWIVEL_YAW}); in that plane the leg is {@link LimbLeg}'s two- or three-link
 * leg (its limits, wide-angle one-way joints, arched posture). Pure (no game classes). Top-level class.
 */
public final class CoreLeg {
	/** PL-026 U2: the root swivel's yaw either way (degrees). */
	public static final double SWIVEL_YAW = 60.0;
	/** A target the leg reaches within this (blocks) counts as reached. */
	public static final double REACH_TOL = 0.05;
	/** The neutral foot: this share of the leg's length below the hip. */
	public static final double STAND_SHARE = 0.75;

	/** Hip pivot (body frame), the leg's facing and right (body frame, horizontal unit vectors). */
	public final double[] hip, fwd, right;
	/** The leg in its own plane. */
	public final LimbLeg leg;
	/** Most hip yaw either way (degrees); a segment's half thickness (blocks); the foot ball's radius. */
	public final JointChain links;
	public final double yawMax, radius, footR = LimbLeg.RADIUS;
	/** Hip-to-foot length when straight, and the farthest the foot may be put (a little short of it). */
	public final double length, reachMax;
	/** The neutral stand: the foot this far below the hip and this far out along the facing (body frame). */
	public final double standH;
	public double standOut;

	/**
	 * A leg built as the game assembles it: base block corner {@code base} (body frame), facing {@code facing2d}, hinges
	 * {k, a, b, n(, wide)} and foot cell as LimbChain / LimbLeg#of read them; {@code swivel}: a root swivel (U2).
	 */
	public CoreLeg(double[] base, int facing2d, int[][] hinges, int[] footCell, boolean swivel) {
		LimbLeg l = LimbLeg.of(facing2d, hinges, footCell);
		if (l == null) {
			throw new IllegalArgumentException("not a leg: under two hinges or too short");
		}
		this.leg = l;
		this.hip = new double[] {base[0] + l.hip[0], base[1] + l.hip[1], base[2] + l.hip[2]};
		this.fwd = LimbKinematics.rotateYaw(LimbKinematics.forward(facing2d), LimbKinematics.mountYaw(hinges));
		this.right = new double[]{-fwd[2], 0, fwd[0]};
		this.yawMax = swivel ? SWIVEL_YAW : LimbKinematics.YAW_MAX;
		int n = 1;
		for (int[] h : hinges) {
			n = Math.max(n, h[3]);
		}
		this.radius = 0.5 * n;
		links = new JointChain(facing2d, hinges, footCell);
		this.length = links.count()>3 ? links.length : l.length();
		this.reachMax = 0.95 * length;
		this.standH = l.arch() ? l.standHeight() : STAND_SHARE * length;
		double flat = Math.sqrt(Math.max(0.0, reachMax * reachMax - standH * standH));
		this.standOut = Math.max(l.standOut(standH), 0.35 * flat);
	}

	/** The neutral foot (body frame): under the hip by {@link #standH}, out along the facing by {@link #standOut}. */
	public double[] neutral() {
		return new double[] {hip[0] + fwd[0] * standOut, hip[1] - standH, hip[2] + fwd[2] * standOut};
	}

	/**
	 * Where the leg puts its foot for a foot target {@code t} (body frame): {@link CorePose} with the yaw (degrees, +
	 * right), the pitches (LimbLeg#joints), the foot it really reaches and how far that is from the target, and the joint
	 * points hip → … → foot (body frame) for the clipping checks.
	 */
	public CorePose solve(double[] t) { return solve(t,null); }

    public CorePose solve(double[] t, double[] bias) { return solve(t,bias,false); }

    public CorePose solve(double[] t,double[] bias,boolean shaped) {
		double dx = t[0] - hip[0], dy = t[1] - hip[1], dz = t[2] - hip[2];
		double df = dx * fwd[0] + dz * fwd[2], ds = dx * right[0] + dz * right[2];
		double yaw = Math.toDegrees(Math.atan2(ds, df));
		double yc = Math.max(-yawMax, Math.min(yawMax, yaw));
		double a = Math.toRadians(yc), ca = Math.cos(a), sa = Math.sin(a);
		double x = df * ca + ds * sa;
		double[] q = shaped ? bias.clone() : leg.joints(x, dy, 1.0);
		double[][] plane;
        if (links.count()>3 || bias!=null) {
            q=java.util.Arrays.copyOf(q,links.count());
            plane=shaped?links.fitShape(q,x,dy):links.fit(q,bias,x,dy);
        } else plane=chain(q);
		double[] end = plane[plane.length - 1];
		double[] px = {fwd[0] * ca + right[0] * sa, 0.0, fwd[2] * ca + right[2] * sa};
		double[][] pts = new double[plane.length + 1][];
		pts[0] = hip.clone();
		for (int i = 0; i < plane.length; i++) {
			pts[i + 1] = new double[] {hip[0] + px[0] * plane[i][0], hip[1] + plane[i][1], hip[2] + px[2] * plane[i][0]};
		}
		double[] foot = pts[pts.length - 1];
		double miss = Math.sqrt(sq(foot[0] - t[0]) + sq(foot[1] - t[1]) + sq(foot[2] - t[2]));
		return new CorePose(yc, q, foot, miss, pts);
	}

	/** Joint points after the hip in the leg's plane {x along, y up} for pitches {@code q} (degrees, LimbLeg#joints). */
	double[][] chain(double[] q) {
		double h = Math.toRadians(q[0]), k = Math.toRadians(q[1]);
		double a1 = leg.rest1 + h, a2 = leg.rest2 + h + k;
		double[] knee = {leg.l1 * Math.cos(a1), leg.l1 * Math.sin(a1)};
		double[] next = {knee[0] + leg.l2 * Math.cos(a2), knee[1] + leg.l2 * Math.sin(a2)};
		if (!leg.threeLink() || q.length < 3) {
			return new double[][] {knee, next};
		}
		double a3 = leg.rest3 + h + k + Math.toRadians(q[2]);
		return new double[][] {knee, next, {next[0] + leg.l3 * Math.cos(a3), next[1] + leg.l3 * Math.sin(a3)}};
	}

	/** The foot target {@code t} (body frame) is reached within {@link #REACH_TOL}. */
	public boolean reaches(double[] t) {
		return solve(t).miss <= REACH_TOL;
	}

	static double sq(double v) {
		return v * v;
	}
}
