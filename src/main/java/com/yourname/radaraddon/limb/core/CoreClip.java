package com.yourname.radaraddon.limb.core;

/**
 * LIMB-7a (PL-026 U6: clipping avoided in planning, the legs' segments have no collision): how far a leg's segments -
 * capsules of the leg's half thickness along its joint points - go into the hull (boxes, body frame), the ground (block
 * columns, world) or another leg; and, for the offline bench, how much of their volume does (sampled). The planner
 * calls the depth checks on a step's landing pose and swing; the bench sums the volume every tick. Pure. Top-level.
 */
public final class CoreClip {
	/** Points along a segment checked (per block). */
	static final double SAMPLE = 4.0;

	private CoreClip() {}

	/**
	 * Deepest any of the capsules hip → … → foot (body frame points {@code pts}, radius {@code r}) goes into the boxes
	 * {minX, minY, minZ, maxX, maxY, maxZ} (body frame); points within {@code skipR} of {@code skip} (the leg's own base)
	 * are not checked.
	 */
	public static double hull(double[][] pts, double r, double[][] boxes, double[] skip, double skipR) {
		return hullDepth(pts, r, boxes, skip, skipR, Double.POSITIVE_INFINITY);
	}

	static boolean clipsHull(double[][] pts, double r, double[][] boxes, double[] skip, double skipR, double limit) {
		return hullDepth(pts, r, boxes, skip, skipR, limit) > limit;
	}

	private static double hullDepth(double[][] pts, double r, double[][] boxes, double[] skip, double skipR, double limit) {
		double worst = 0.0;
		for (int s = 0; s + 1 < pts.length; s++) {
			double[] a = pts[s], b = pts[s + 1];
			int k = Math.max(2, (int) Math.ceil(dist(a, b) * SAMPLE) + 1);
			double vx = b[0] - a[0], vy = b[1] - a[1], vz = b[2] - a[2];
			// The interpolated endpoints bound every sample, including at large shipyard coordinates.
			// Reject whole boxes before looping over the original points. Keep the exact depth test.
			double x0 = Math.min(a[0], a[0] + vx) - r, x1 = Math.max(a[0], a[0] + vx) + r;
			double y0 = Math.min(a[1], a[1] + vy) - r, y1 = Math.max(a[1], a[1] + vy) + r;
			double z0 = Math.min(a[2], a[2] + vz) - r, z1 = Math.max(a[2], a[2] + vz) + r;
			for (double[] bx : boxes) {
				if (bx[0] > x1 || bx[3] < x0 || bx[1] > y1 || bx[4] < y0 || bx[2] > z1 || bx[5] < z0) continue;
				for (int i = 0; i < k; i++) {
					double u = i / (double) (k - 1);
					double x = a[0] + vx * u, y = a[1] + vy * u, z = a[2] + vz * u;
					if (skip != null && sq(x - skip[0]) + sq(y - skip[1]) + sq(z - skip[2]) < skipR * skipR) continue;
					double dx = Math.max(Math.max(bx[0] - x, 0.0), x - bx[3]);
					double dy = Math.max(Math.max(bx[1] - y, 0.0), y - bx[4]);
					double dz = Math.max(Math.max(bx[2] - z, 0.0), z - bx[5]);
					double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
					double in = d > 0.0 ? r - d : r + Math.min(Math.min(Math.min(x - bx[0], bx[3] - x), Math.min(y - bx[1], bx[4] - y)),
							Math.min(z - bx[2], bx[5] - z));
					worst = Math.max(worst, in);
					if (worst > limit) return worst;
				}
			}
		}
		return worst;
	}

	/**
	 * Deepest any capsule (world points {@code pts}, radius {@code r}) goes under the ground's column tops; the foot ball at
	 * the chain's end is the foot (it stands on the ground) - only the segments above it count, from {@code footSkip}
	 * (blocks) back from the end.
	 */
	public static double ground(double[][] pts, double r, double footSkip, CoreGround g) {
		double worst = 0.0;
		double total = 0.0;
		for (int s = 0; s + 1 < pts.length; s++) {
			total += dist(pts[s], pts[s + 1]);
		}
		double run = 0.0;
		for (int s = 0; s + 1 < pts.length; s++) {
			double[] a = pts[s], b = pts[s + 1];
			double len = dist(a, b);
			int k = Math.max(2, (int) Math.ceil(len * SAMPLE) + 1);
			for (int i = 0; i < k; i++) {
				double u = i / (double) (k - 1);
				if (run + u * len > total - footSkip) {
					break;
				}
				double x = a[0] + (b[0] - a[0]) * u, y = a[1] + (b[1] - a[1]) * u, z = a[2] + (b[2] - a[2]) * u;
				double top = g.top((int) Math.floor(x), (int) Math.floor(z));
				if (Double.isFinite(top)) {
					worst = Math.max(worst, top - (y - r));
				}
			}
			run += len;
		}
		return worst;
	}

	/** How far two capsule chains overlap (the sum of their radii less their segments' closest distance; ≤ 0: apart). */
	public static double legs(double[][] a, double ra, double[][] b, double rb) {
		double worst = Double.NEGATIVE_INFINITY;
		for (int i = 0; i + 1 < a.length; i++) {
			for (int j = 0; j + 1 < b.length; j++) {
				worst = Math.max(worst, ra + rb - segDist(a[i], a[i + 1], b[j], b[j + 1]));
			}
		}
		return worst;
	}

	/**
	 * Bench: the volume (blocks³) of capsule chain {@code pts} (radius {@code r}) inside {@code inside} - sampled on a grid
	 * of {@code step} along each segment and across it.
	 */
	public static double volume(double[][] pts, double r, double step, Inside inside) {
		double vol = 0.0;
		int rings = Math.max(1, (int) Math.round(r / step));
		for (int s = 0; s + 1 < pts.length; s++) {
			double[] a = pts[s], b = pts[s + 1];
			double len = dist(a, b);
			if (len < 1.0e-9) {
				continue;
			}
			double[] t = {(b[0] - a[0]) / len, (b[1] - a[1]) / len, (b[2] - a[2]) / len};
			double[] e1 = Math.abs(t[1]) < 0.9 ? cross(t, new double[] {0, 1, 0}) : cross(t, new double[] {1, 0, 0});
			normalize(e1);
			double[] e2 = cross(t, e1);
			int k = Math.max(1, (int) Math.ceil(len / step));
			double dl = len / k;
			for (int i = 0; i < k; i++) {
				double u = (i + 0.5) * dl;
				double cx = a[0] + t[0] * u, cy = a[1] + t[1] * u, cz = a[2] + t[2] * u;
				for (int ring = 0; ring < rings; ring++) {
					double r0 = r * ring / rings, r1 = r * (ring + 1) / rings, rm = 0.5 * (r0 + r1);
					int spokes = Math.max(1, (int) Math.ceil(2.0 * Math.PI * rm / step));
					double area = Math.PI * (r1 * r1 - r0 * r0) / spokes;
					for (int sp = 0; sp < spokes; sp++) {
						double ang = 2.0 * Math.PI * (sp + 0.5) / spokes;
						double ca = Math.cos(ang) * rm, sa = Math.sin(ang) * rm;
						double x = cx + e1[0] * ca + e2[0] * sa, y = cy + e1[1] * ca + e2[1] * sa, z = cz + e1[2] * ca + e2[2] * sa;
						if (inside.at(x, y, z)) {
							vol += area * dl;
						}
					}
				}
			}
		}
		return vol;
	}

	/** Bench: a point is inside an obstacle. */
	public interface Inside {
		boolean at(double x, double y, double z);
	}

	/** Closest distance between segments pq and rs. */
	public static double segDist(double[] p, double[] q, double[] r, double[] s) {
		double[] d1 = {q[0] - p[0], q[1] - p[1], q[2] - p[2]}, d2 = {s[0] - r[0], s[1] - r[1], s[2] - r[2]};
		double[] w = {p[0] - r[0], p[1] - r[1], p[2] - r[2]};
		double a = dot(d1, d1), e = dot(d2, d2), f = dot(d2, w);
		double sN, tN;
		if (a <= 1.0e-12 && e <= 1.0e-12) {
			return Math.sqrt(dot(w, w));
		}
		if (a <= 1.0e-12) {
			sN = 0.0;
			tN = clamp01(f / e);
		} else {
			double c = dot(d1, w);
			if (e <= 1.0e-12) {
				tN = 0.0;
				sN = clamp01(-c / a);
			} else {
				double b = dot(d1, d2), den = a * e - b * b;
				sN = den != 0.0 ? clamp01((b * f - c * e) / den) : 0.0;
				tN = (b * sN + f) / e;
				if (tN < 0.0) {
					tN = 0.0;
					sN = clamp01(-c / a);
				} else if (tN > 1.0) {
					tN = 1.0;
					sN = clamp01((b - c) / a);
				}
			}
		}
		double dx = w[0] + d1[0] * sN - d2[0] * tN, dy = w[1] + d1[1] * sN - d2[1] * tN, dz = w[2] + d1[2] * sN - d2[2] * tN;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	static double clamp01(double v) {
		return v < 0.0 ? 0.0 : v > 1.0 ? 1.0 : v;
	}

	static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	static double[] cross(double[] a, double[] b) {
		return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	static void normalize(double[] a) {
		double n = Math.sqrt(dot(a, a));
		if (n > 0.0) {
			a[0] /= n;
			a[1] /= n;
			a[2] /= n;
		}
	}

	static double dist(double[] a, double[] b) {
		return Math.sqrt(sq(a[0] - b[0]) + sq(a[1] - b[1]) + sq(a[2] - b[2]));
	}

	static double sq(double v) {
		return v * v;
	}
}
