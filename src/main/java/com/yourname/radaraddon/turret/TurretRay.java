package com.yourname.radaraddon.turret;

import java.util.ArrayList;
import java.util.List;

/**
 * PL-023 P1: the grid cells a segment passes through, in order (Amanatides-Woo). Coordinates are a turret part's local
 * blocks (cell (x, y, z) spans [x, x+1) on each axis). Pure Java. Top-level class.
 */
public final class TurretRay {
	private TurretRay() {}

	/**
	 * Cells of the segment a → b, nearest first: rows {x, y, z, tEnter} with tEnter in [0, 1] along the segment (0 for
	 * the cell holding a). At most {@code max} rows; a non-finite or zero-length segment gives the start cell only (or
	 * nothing when not finite).
	 */
	public static List<double[]> cells(double ax, double ay, double az, double bx, double by, double bz, int max) {
		List<double[]> out = new ArrayList<>();
		if (!fin(ax) || !fin(ay) || !fin(az) || !fin(bx) || !fin(by) || !fin(bz) || max <= 0) {
			return out;
		}
		int x = (int) Math.floor(ax), y = (int) Math.floor(ay), z = (int) Math.floor(az);
		int ex = (int) Math.floor(bx), ey = (int) Math.floor(by), ez = (int) Math.floor(bz);
		double dx = bx - ax, dy = by - ay, dz = bz - az;
		int sx = dx > 0 ? 1 : dx < 0 ? -1 : 0, sy = dy > 0 ? 1 : dy < 0 ? -1 : 0, sz = dz > 0 ? 1 : dz < 0 ? -1 : 0;
		double tx = next(ax, x, dx, sx), ty = next(ay, y, dy, sy), tz = next(az, z, dz, sz);
		double ddx = sx == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dx);
		double ddy = sy == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dy);
		double ddz = sz == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dz);
		double t = 0.0;
		while (out.size() < max) {
			out.add(new double[] {x, y, z, t});
			if (x == ex && y == ey && z == ez) {
				break;
			}
			if (tx <= ty && tx <= tz) {
				t = tx;
				tx += ddx;
				x += sx;
			} else if (ty <= tz) {
				t = ty;
				ty += ddy;
				y += sy;
			} else {
				t = tz;
				tz += ddz;
				z += sz;
			}
			if (t > 1.0) {
				break;
			}
		}
		return out;
	}

	/** Segment parameter at which the walk leaves cell {@code c} along one axis (infinite when not moving on it). */
	private static double next(double a, int c, double d, int s) {
		if (s == 0) {
			return Double.POSITIVE_INFINITY;
		}
		double edge = s > 0 ? c + 1.0 : c;
		return (edge - a) / d;
	}

	private static boolean fin(double v) {
		return Double.isFinite(v);
	}
}
