package com.yourname.radaraddon.transition.rail;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * CVBG-RAIL-1 §3.3 / §3.8: what the carriage would run into. Only the "leading" cells are checked: those whose
 * neighbour in the direction of travel (in the structure's own frame) is not part of the structure. For each leading
 * cell five points of its front face (centre and four corners pulled in by {@link #INSET}) are placed in the world by
 * the pose at path position u; a point inside a solid (or unloaded) block means contact. {@link #contact} walks from u0
 * to u1 in steps of at most {@link #STEP} and bisects the first blocked step to {@link #TOLERANCE}. Pure; top-level class.
 */
public final class CarriageSweep {

	public static final double INSET = 0.05, STEP = 0.25, TOLERANCE = 1.0e-9;
	/**
	 * Gate-3 review H1: a carriage pressed against a block (gravity or a drive pushing it every tick) is answered by one
	 * probe this far ahead instead of a full bisection.
	 */
	public static final double PROBE = 1.0e-7;

	/** World point of a carriage-local point at path position u (the pose). */
	@FunctionalInterface
	public interface Pose {
		double[] world(double u, double lx, double ly, double lz);
	}

	/** Solid or unloaded at this block (loaded chunks only are read; unloaded counts as solid). */
	@FunctionalInterface
	public interface Solid {
		boolean blocked(int x, int y, int z);
	}

	private CarriageSweep() {}

	/** Leading cells of {@code cells} (local {x,y,z}) for travel along the local unit direction {@code dir}. */
	public static int[][] leading(int[][] cells, int[] dir) {
		Set<Long> set = new HashSet<>();
		for (int[] c : cells) {
			set.add(key(c[0], c[1], c[2]));
		}
		List<int[]> out = new ArrayList<>();
		for (int[] c : cells) {
			if (!set.contains(key(c[0] + dir[0], c[1] + dir[1], c[2] + dir[2]))) {
				out.add(c.clone());
			}
		}
		return out.toArray(new int[0][]);
	}

	/** Local face points (centre + four inset corners) of a cell's face toward {@code dir}. */
	public static double[][] facePoints(int[] c, int[] dir) {
		// the face plane: cell centre + 0.5·dir; its two in-plane axes are the other two local axes
		double cx = c[0] + 0.5 * dir[0], cy = c[1] + 0.5 * dir[1], cz = c[2] + 0.5 * dir[2];
		int[] a = dir[0] != 0 ? new int[] {0, 1, 0} : new int[] {1, 0, 0};
		int[] b = dir[2] != 0 ? new int[] {0, 1, 0} : new int[] {0, 0, 1};
		if (dir[1] != 0) {
			a = new int[] {1, 0, 0};
			b = new int[] {0, 0, 1};
		}
		double h = 0.5 - INSET;
		double[][] p = new double[5][];
		p[0] = new double[] {cx, cy, cz};
		int k = 1;
		for (int sa = -1; sa <= 1; sa += 2) {
			for (int sb = -1; sb <= 1; sb += 2) {
				p[k++] = new double[] {cx + sa * h * a[0] + sb * h * b[0], cy + sa * h * a[1] + sb * h * b[1],
						cz + sa * h * a[2] + sb * h * b[2]};
			}
		}
		return p;
	}

	/** Is any leading face point inside a blocked block at path position u? */
	public static boolean blockedAt(double u, int[][] lead, int[] dir, Pose pose, Solid solid) {
		return blockedAt(u, faces(lead, dir), pose, solid);
	}

	/** The world blocks the leading faces touch at path position u (for tests and logs). */
	public static Set<List<Integer>> touched(double u, int[][] lead, int[] dir, Pose pose) {
		Set<List<Integer>> out = new HashSet<>();
		for (int[] c : lead) {
			for (double[] lp : facePoints(c, dir)) {
				double[] w = pose.world(u, lp[0], lp[1], lp[2]);
				out.add(List.of((int) Math.floor(w[0]), (int) Math.floor(w[1]), (int) Math.floor(w[2])));
			}
		}
		return out;
	}

	/**
	 * Moving from u0 to u1: u1 if nothing is hit; otherwise the furthest position (toward u1) at which no leading point
	 * is blocked, to {@link #TOLERANCE}. If already blocked at u0 the carriage stays at u0.
	 */
	public static double contact(double u0, double u1, int[][] lead, int[] dir, Pose pose, Solid solid) {
		return contact(u0, u1, faces(lead, dir), pose, solid);
	}

	/** Every leading cell's face points, flattened (computed once per tick and direction). */
	public static double[][] faces(int[][] lead, int[] dir) {
		double[][] out = new double[lead.length * 5][];
		int k = 0;
		for (int[] c : lead) {
			for (double[] p : facePoints(c, dir)) {
				out[k++] = p;
			}
		}
		return out;
	}

	/** {@link #blockedAt} over precomputed face points. */
	public static boolean blockedAt(double u, double[][] faces, Pose pose, Solid solid) {
		for (double[] lp : faces) {
			double[] w = pose.world(u, lp[0], lp[1], lp[2]);
			if (solid.blocked((int) Math.floor(w[0]), (int) Math.floor(w[1]), (int) Math.floor(w[2]))) {
				return true;
			}
		}
		return false;
	}

	/** {@link #contact} over precomputed face points. */
	public static double contact(double u0, double u1, double[][] faces, Pose pose, Solid solid) {
		if (u1 == u0 || blockedAt(u0, faces, pose, solid)) {
			return u0;
		}
		double span = u1 - u0;
		// already touching (the steady state of a carriage held against a wall): one probe, no bisection
		double probe = u0 + Math.signum(span) * Math.min(Math.abs(span), PROBE);
		if (blockedAt(probe, faces, pose, solid)) {
			return u0;
		}
		int steps = Math.max(1, (int) Math.ceil(Math.abs(span) / STEP));
		double free = u0;
		for (int i = 1; i <= steps; i++) {
			double u = u0 + span * i / steps;
			if (blockedAt(u, faces, pose, solid)) {
				double lo = free, hi = u;
				while (Math.abs(hi - lo) > TOLERANCE) {
					double mid = 0.5 * (lo + hi);
					if (blockedAt(mid, faces, pose, solid)) {
						hi = mid;
					} else {
						lo = mid;
					}
				}
				return lo;
			}
			free = u;
		}
		return u1;
	}

	/**
	 * Two carriages on one path, each occupying [anchor + min, anchor + max] along it: the furthest anchor position of
	 * the mover (from u0 toward u1) before the intervals touch; u1 if they do not.
	 */
	public static double carriageContact(double u0, double u1, double minA, double maxA, double otherMin, double otherMax) {
		if (u1 > u0) {
			double limit = otherMin - maxA;
			if (u0 + maxA <= otherMin && u1 > limit) {
				return Math.max(u0, limit);
			}
		} else if (u1 < u0) {
			double limit = otherMax - minA;
			if (u0 + minA >= otherMax && u1 < limit) {
				return Math.min(u0, limit);
			}
		}
		return u1;
	}

	private static long key(int x, int y, int z) {
		return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
	}
}
