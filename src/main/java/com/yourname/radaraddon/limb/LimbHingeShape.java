package com.yourname.radaraddon.limb;

/**
 * LIMB-2 (user 11-16 「1x1 2x2 3x3 5x5 面积的铰链 模型也要反复叠代」): the shape of an n x n x n hinge, one function
 * for the block models (tools/ai/limb/hinge_models.py evaluates the same formula), the collision / outline shapes and
 * the tests.
 * <p>
 * Hinge-local frame, the cube [0, n]^3: X along the barrel = the limb's right, Y up, Z along the limb toward its tip;
 * the pivot is the cube's centre (c, c, c), c = n / 2. A "D": toward the parent (Z &lt; c) a half cylinder about the
 * barrel axis, toward the child (Z &ge; c) a block - turned about the pivot by up to 90 degrees either way it stays in
 * its cube, so it never cuts into the parent segment; the child face (Z = n) is a plate the next blocks sit on. Two
 * shallow grooves round the barrel at a third and two thirds of its length (it reads as knuckles). At both barrel ends a
 * hub: a ring set back from the end and the axle standing out to it (iteration 2, real-game screenshots 11-16).
 * Material 0 = empty, 1 = body, 2 = hub ring, 3 = axle.
 * <p>
 * Cells: index (ik * n + ia) * n + ib for the cell ik along the limb, ia to its right, ib up (from the cube's first,
 * leftmost, lowest cell). Pure (no game classes). Top-level class.
 */
public final class LimbHingeShape {
	/** Hinge sizes (cells across): one block type each. */
	public static final int[] SIZES = {1, 2, 3, 5};
	public static final int EMPTY = 0, BODY = 1, HUB = 2, AXLE = 3;

	private LimbHingeShape() {}

	public static boolean isSize(int n) {
		for (int s : SIZES) {
			if (s == n) {
				return true;
			}
		}
		return false;
	}

	/** Gap between the barrel and the cube's sides (blocks). */
	public static double margin(int n) {
		return 1.0 / 16.0;
	}

	/** Length of each hub along the barrel (blocks). */
	public static double hubLength(int n) {
		return (n <= 1 ? 2 : n == 2 ? 3 : n == 3 ? 4 : 5) / 16.0;
	}

	/** Hub radius (blocks). */
	public static double hubRadius(int n) {
		return 0.42 * n / 2.0;
	}

	/** Axle radius (blocks): half the hub's. */
	public static double axleRadius(int n) {
		return 0.5 * hubRadius(n);
	}

	/** Width and depth of the two grooves round the barrel (blocks). */
	public static double grooveWidth(int n) {
		return n / 16.0;
	}

	public static double grooveDepth(int n) {
		return (n <= 2 ? 1 : 2) / 16.0;
	}

	/** Material at hinge-local (x, y, z). */
	public static int material(int n, double x, double y, double z) {
		if (x < 0.0 || y < 0.0 || z < 0.0 || x > n || y > n || z > n) {
			return EMPTY;
		}
		double c = n / 2.0, r = c - margin(n), e = hubLength(n), h = hubRadius(n);
		double dy = y - c, dz = z - c;
		if (x >= e && x <= n - e) {
			double g = grooveWidth(n) / 2.0;
			if (Math.abs(x - n / 3.0) <= g || Math.abs(x - 2.0 * n / 3.0) <= g) {
				r -= grooveDepth(n);
			}
			if (z >= c) {
				return Math.abs(dy) <= r ? BODY : EMPTY;
			}
			return dz * dz + dy * dy <= r * r ? BODY : EMPTY;
		}
		double d2 = dz * dz + dy * dy, a = axleRadius(n);
		if (d2 <= a * a) {
			return AXLE;
		}
		return Math.min(x, n - x) >= 0.45 * e && d2 <= h * h ? HUB : EMPTY;
	}

	public static int cells(int n) {
		return n * n * n;
	}

	public static int cell(int n, int ik, int ia, int ib) {
		return (ik * n + ia) * n + ib;
	}

	/** {ik, ia, ib} of a cell index. */
	public static int[] cellCoords(int n, int cell) {
		return new int[] {cell / (n * n), (cell / n) % n, cell % n};
	}

	/**
	 * Material at a point of the block holding cell {@code cell} of a hinge facing {@code facing2d} (the limb's direction,
	 * 2D data value): (px, py, pz) in that block, 0..1 from its lowest corner.
	 */
	public static int materialInBlock(int n, int facing2d, int cell, double px, double py, double pz) {
		double[] f = LimbKinematics.forward(facing2d), s = LimbKinematics.right(facing2d);
		int[] ic = cellCoords(n, cell);
		double dx = px - 0.5, dz = pz - 0.5;
		double z = ic[0] + 0.5 + dx * f[0] + dz * f[2];
		double x = ic[1] + 0.5 + dx * s[0] + dz * s[2];
		return material(n, x, ic[2] + py, z);
	}

	/**
	 * Solid voxels of that block at {@code res} per side: bit (vx * res + vy) * res + vz set when the voxel's centre is
	 * inside the hinge.
	 */
	public static java.util.BitSet voxels(int n, int facing2d, int cell, int res) {
		java.util.BitSet out = new java.util.BitSet(res * res * res);
		for (int vx = 0; vx < res; vx++) {
			for (int vy = 0; vy < res; vy++) {
				for (int vz = 0; vz < res; vz++) {
					if (materialInBlock(n, facing2d, cell, (vx + 0.5) / res, (vy + 0.5) / res, (vz + 0.5) / res) != EMPTY) {
						out.set((vx * res + vy) * res + vz);
					}
				}
			}
		}
		return out;
	}
}
