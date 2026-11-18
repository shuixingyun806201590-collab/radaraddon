package com.yourname.radaraddon.limb.core;

/**
 * LIMB-7a: the ground under the walker: the top of world column (x, z) (blocks; the game reads only loaded chunks, an
 * unknown column answers NaN) - the ground a walker on its feet stands over (an overhang above it is not its ground).
 * LIMB-9: {@link #solid} - any block cell, for feet on walls and ceilings (default: below the column's top). Top-level.
 */
public interface CoreGround {
	double top(int x, int z);

	/** Whether block cell (x, y, z) is solid (a foot can stand on its faces). */
	default boolean solid(int x, int y, int z) {
		double t = top(x, z);
		return Double.isFinite(t) && y < t;
	}

	/**
	 * LIMB-9: the first solid cell along the ray {@code from} + t {@code dir} (unit), 0 < t ≤ {@code max} (voxel walk,
	 * Amanatides-Woo): {hit x, y, z, face normal x, y, z, t}; null if none. A ray starting inside a solid cell hits it
	 * at once with the normal against the ray.
	 */
	default double[] cast(double[] from, double[] dir, double max) {
		int x = (int) Math.floor(from[0]), y = (int) Math.floor(from[1]), z = (int) Math.floor(from[2]);
		if (solid(x, y, z)) {
			return new double[] {from[0], from[1], from[2], -dir[0], -dir[1], -dir[2], 0.0};
		}
		int sx = dir[0] > 0 ? 1 : -1, sy = dir[1] > 0 ? 1 : -1, sz = dir[2] > 0 ? 1 : -1;
		double tx = Math.abs(dir[0]) < 1e-12 ? Double.POSITIVE_INFINITY : ((sx > 0 ? x + 1 - from[0] : from[0] - x) / Math.abs(dir[0]));
		double ty = Math.abs(dir[1]) < 1e-12 ? Double.POSITIVE_INFINITY : ((sy > 0 ? y + 1 - from[1] : from[1] - y) / Math.abs(dir[1]));
		double tz = Math.abs(dir[2]) < 1e-12 ? Double.POSITIVE_INFINITY : ((sz > 0 ? z + 1 - from[2] : from[2] - z) / Math.abs(dir[2]));
		double dx = Math.abs(dir[0]) < 1e-12 ? Double.POSITIVE_INFINITY : 1.0 / Math.abs(dir[0]);
		double dy = Math.abs(dir[1]) < 1e-12 ? Double.POSITIVE_INFINITY : 1.0 / Math.abs(dir[1]);
		double dz = Math.abs(dir[2]) < 1e-12 ? Double.POSITIVE_INFINITY : 1.0 / Math.abs(dir[2]);
		for (int it = 0; it < 512; it++) {
			double t;
			int ax;
			if (tx <= ty && tx <= tz) {
				t = tx; x += sx; tx += dx; ax = 0;
			} else if (ty <= tz) {
				t = ty; y += sy; ty += dy; ax = 1;
			} else {
				t = tz; z += sz; tz += dz; ax = 2;
			}
			if (t > max) {
				return null;
			}
			if (solid(x, y, z)) {
				double[] n = {0, 0, 0};
				n[ax] = ax == 0 ? -sx : ax == 1 ? -sy : -sz;
				return new double[] {from[0] + dir[0] * t, from[1] + dir[1] * t, from[2] + dir[2] * t, n[0], n[1], n[2], t};
			}
		}
		return null;
	}
}
