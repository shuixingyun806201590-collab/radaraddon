package com.yourname.radaraddon.crane.rig;

import com.yourname.radaraddon.crane.CraneHoistMath;

/**
 * RIG-2 (PL-013 flat crane): forward kinematics of a crane rig. Pure maths (no game classes), so the offline harness runs
 * the real thing (tools/ai/test_crane_rig_kinematics.py).
 * <p>
 * Positions are block cells relative to the crane base, with a cell's centre on the integer point: a part's position here
 * is its entity anchor relative to the base (anchor = pivot centre - 0.5, RIG-0), so at rest it is the part's pivot cell.
 * Rotations are unit quaternions {w, x, y, z} (CraneRigMath), local → base frame about the part's pivot.
 * <ul>
 *   <li>root: turns by the slew about the base's facing normal, about its pivot (the seed cell, on the base's axis);
 *       GAN-2 travel root (a gantry base): not turned, moved along the base's facing by the travel;</li>
 *   <li>luff: R = R_parent · Rot(+axis, up · angle), about the hinge cell (its pin), which moves with the parent;</li>
 *   <li>slide: R = R_parent, moved by the extension along R_parent · (tip facing);</li>
 *   <li>trolley (GAN-1): the same as a slide, along R_parent · (trolley facing), both ways;</li>
 *   <li>hoist: hangs plumb (base frame -y) from the guide sheave under the boom head (CraneHoistMath), by HANG0 + rope;
 *       turned by the slew when the base stands vertical (stays upright), not turned otherwise. Disassembly
 *       ({@link #restPose}): rigid with the rest of the crane instead.</li>
 * </ul>
 * Top-level class.
 */
public final class CraneRigKinematics {

	/** Unit vectors of the facings, Direction 3D order (down, up, north, south, west, east). */
	static final int[][] DIR = CraneRigLayout.DIR;

	private CraneRigKinematics() {}

	/** One part row (as CraneRigPart): joint kind, parent row, joint cell, cut face, pivot cell (both base-relative), axis, up. */
	public static final class Row {
		public final int kind;
		public final int parent;
		public final int[] joint;
		public final int cut;
		public final int[] pivot;
		/** Turn axis index (0 x, 1 y, 2 z): the luff axis for a luff row. */
		public final int axis;
		/** Luff: +1 when a positive turn about +axis raises the boom, -1 otherwise. */
		public final int up;

		public Row(int kind, int parent, int[] joint, int cut, int[] pivot, int axis, int up) {
			this.kind = kind;
			this.parent = parent;
			this.joint = joint.clone();
			this.cut = cut;
			this.pivot = pivot.clone();
			this.axis = axis;
			this.up = up < 0 ? -1 : 1;
		}
	}

	/** Pose of one part: entity anchor relative to the base (pivot cell at rest) and its rotation. */
	public static final class Pose {
		public final double[] anchor;
		public final double[] q;

		Pose(double[] anchor, double[] q) {
			this.anchor = anchor;
			this.q = q;
		}
	}

	/**
	 * Poses of every row for the joint values {@code v} (row order; parents before children, as CraneRigLayout lists
	 * them): v[root] slew (deg), v[luff] angle (deg, up positive), v[slide] extension (blocks), v[hoist] rope (blocks).
	 */
	public static Pose[] solve(int baseFacing, Row[] rows, double[] v) {
		return solve(baseFacing, rows, v, false);
	}

	/**
	 * {@code rest}: the disassembly variant - the hook goes with the rest of the crane as one rigid body (RIG-2 review 1):
	 * hung plumb from the sheave, a hook on a horizontal-axis base turned a quarter or half would land in its own boom.
	 */
	static Pose[] solve(int baseFacing, Row[] rows, double[] v, boolean rest) {
		Pose[] out = new Pose[rows.length];
		double[] q0 = CraneRigMath.IDENTITY;
		for (int i = 0; i < rows.length; i++) {
			Row r = rows[i];
			double val = i < v.length && Double.isFinite(v[i]) ? v[i] : 0.0;
			if (r.kind == CraneRigLayout.ROOT || r.parent < 0 || r.parent >= i) {
				int[] n = DIR[baseFacing];
				double[] q = r.kind == CraneRigLayout.ROOT ? CraneRigMath.axisAngle(n[0], n[1], n[2], val) : CraneRigMath.IDENTITY;
				if (i == 0) {
					q0 = q;
				}
				double t = r.kind == CraneRigLayout.TRAVEL ? val : 0.0;
				out[i] = new Pose(new double[] {r.pivot[0] + n[0] * t, r.pivot[1] + n[1] * t, r.pivot[2] + n[2] * t}, q);
				continue;
			}
			Pose p = out[r.parent];
			Row pr = rows[r.parent];
			double[] q;
			double[] at;
			switch (r.kind) {
				case CraneRigLayout.LUFF -> {
					double[] e = unit(r.axis);
					q = CraneRigMath.normalize(CraneRigMath.mul(p.q, CraneRigMath.axisAngle(e[0], e[1], e[2], r.up * val)));
					at = add(p.anchor, CraneRigMath.rotate(p.q, r.pivot[0] - pr.pivot[0], r.pivot[1] - pr.pivot[1],
							r.pivot[2] - pr.pivot[2]));
				}
				case CraneRigLayout.SLIDE, CraneRigLayout.TROLLEY -> {
					int[] n = DIR[r.cut];
					q = p.q;
					at = add(p.anchor, CraneRigMath.rotate(p.q, r.pivot[0] - pr.pivot[0] + n[0] * val,
							r.pivot[1] - pr.pivot[1] + n[1] * val, r.pivot[2] - pr.pivot[2] + n[2] * val));
				}
				case CraneRigLayout.HOIST -> {
					if (rest) {
						q = p.q;
						at = add(p.anchor, CraneRigMath.rotate(p.q, r.pivot[0] - pr.pivot[0], r.pivot[1] - pr.pivot[1],
								r.pivot[2] - pr.pivot[2]));
					} else {
						double[] head = add(p.anchor, CraneRigMath.rotate(p.q, r.joint[0] - pr.pivot[0], r.joint[1] - pr.pivot[1],
								r.joint[2] - pr.pivot[2]));
						double[] sheave = add(head, CraneRigMath.rotate(p.q, 0.0, -CraneHoistMath.PIVOT_DOWN, 0.0));
						double rope = Math.max(0.0, val);
						at = new double[] {sheave[0], sheave[1] - CraneHoistMath.HANG0 - rope, sheave[2]};
						q = CraneRigLayout.axisOf(baseFacing) == 1 ? q0 : CraneRigMath.IDENTITY;
					}
				}
				default -> {
					q = p.q;
					at = add(p.anchor, CraneRigMath.rotate(p.q, r.pivot[0] - pr.pivot[0], r.pivot[1] - pr.pivot[1],
							r.pivot[2] - pr.pivot[2]));
				}
			}
			out[i] = new Pose(at, q);
		}
		return out;
	}

	/**
	 * Disassembly pose: the slew snapped to the nearest quarter turn, every other joint at 0, the whole crane (hook too)
	 * one rigid body turned that many quarters about the base's axis: R = R0, c = c0 + R0·(c_rest - c0_rest). Anchors are
	 * whole blocks up to rounding error, rounded here.
	 */
	public static Pose[] restPose(int baseFacing, Row[] rows, double slew) {
		double[] v = new double[rows.length];
		if (v.length > 0) {
			v[0] = snapSlew(slew);
			if (rows[0].kind == CraneRigLayout.TRAVEL) {
				// GAN-2 (user 11-05: "瞬间回原位"): a gantry goes back where it was assembled
				v[0] = 0.0;
			}
		}
		Pose[] p = solve(baseFacing, rows, v, true);
		for (int i = 0; i < p.length; i++) {
			double[] a = p[i].anchor;
			p[i] = new Pose(new double[] {Math.round(a[0]), Math.round(a[1]), Math.round(a[2])}, p[i].q);
		}
		return p;
	}

	/**
	 * 11-04 glue fix: a glue box of the crane as built ({x0, y0, z0, x1, y1, z1}, relative to the base block's corner) in
	 * the disassembly pose - turned with the whole crane by the snapped slew about the base's axis through the base
	 * block's centre (the root part's pivot lies on that axis, restPose); corners rounded to 1e-6.
	 */
	public static double[] restBox(int baseFacing, double slew, double[] box) {
		int[] n = DIR[baseFacing];
		double[] q = CraneRigMath.axisAngle(n[0], n[1], n[2], snapSlew(slew));
		double[] lo = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
		double[] hi = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
		for (int c = 0; c < 8; c++) {
			double[] v = CraneRigMath.rotate(q, box[(c & 1) == 0 ? 0 : 3] - 0.5, box[(c & 2) == 0 ? 1 : 4] - 0.5,
					box[(c & 4) == 0 ? 2 : 5] - 0.5);
			for (int k = 0; k < 3; k++) {
				double x = Math.round((v[k] + 0.5) * 1.0e6) / 1.0e6;
				lo[k] = Math.min(lo[k], x);
				hi[k] = Math.max(hi[k], x);
			}
		}
		return new double[] {lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]};
	}

	/** Nearest whole quarter turn (degrees). */
	public static double snapSlew(double deg) {
		return Double.isFinite(deg) ? 90.0 * Math.round(deg / 90.0) : 0.0;
	}

	/**
	 * Luff "up" sign (OrdinanceTelNestOps.luffUpSign): the arm from the hinge centre to the centroid of the luffing part's
	 * blocks; +1 when (axis × arm).y &gt; 0 (a positive turn raises it), -1 when &lt; 0, +1 for a vertical arm.
	 */
	public static int luffUpSign(int[] hinge, int axis, int[][] blocks) {
		if (blocks == null || blocks.length == 0) {
			return 1;
		}
		double sx = 0.0, sz = 0.0;
		for (int[] b : blocks) {
			sx += b[0] - hinge[0];
			sz += b[2] - hinge[2];
		}
		double ax = sx / blocks.length, az = sz / blocks.length;
		double[] e = unit(axis);
		double vy = e[2] * ax - e[0] * az;
		return vy > 1.0e-4 ? 1 : vy < -1.0e-4 ? -1 : 1;
	}

	/** Base-frame position of a part-local cell offset {@code local} (relative to the part's pivot) under pose p. */
	public static double[] point(Pose p, double lx, double ly, double lz) {
		return add(p.anchor, CraneRigMath.rotate(p.q, lx, ly, lz));
	}

	static double[] unit(int axis) {
		return new double[] {axis == 0 ? 1.0 : 0.0, axis == 1 ? 1.0 : 0.0, axis == 2 ? 1.0 : 0.0};
	}

	static double[] add(double[] a, double[] b) {
		return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
	}
}
