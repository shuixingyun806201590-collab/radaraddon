package com.yourname.radaraddon.airc;

/**
 * AIRC-4a: where a level plane cuts a box of the ship as the ship lies: the convex polygon the sea's surface would show
 * inside that box. No Minecraft types, nothing allocated (the caller brings the lists).
 */
public final class AircWaterline {
	private AircWaterline() {
	}

	/**
	 * The cut of the plane y = h through box b of the grid (origin ox, oy, oz) under the shipyard-to-world map m. The corners
	 * go into poly (world x, y, z each, in order round the polygon; room for six); corner and angle are working lists of 24
	 * and 6. Returns the number of corners: 0 when the plane misses the box or only touches it.
	 */
	public static int cut(double[] m, int ox, int oy, int oz, AircBox b, double h, double[] poly, double[] corner, double[] angle) {
		return cut(m, ox + b.x0, oy + b.y0, oz + b.z0, ox + b.x1, oy + b.y1, oz + b.z1, h, poly, corner, angle);
	}

	/** The same for a box given by its two corners in shipyard coordinates (a column of a box, a part of an opening). */
	public static int cut(double[] m, double x0, double y0, double z0, double x1, double y1, double z1, double h, double[] poly, double[] corner, double[] angle) {
		double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
		for (int c = 0; c < 8; c++) {
			double lx = (c & 1) == 0 ? x0 : x1, ly = (c & 2) == 0 ? y0 : y1, lz = (c & 4) == 0 ? z0 : z1;
			double wy = m[4] * lx + m[5] * ly + m[6] * lz + m[7];
			corner[3 * c] = m[0] * lx + m[1] * ly + m[2] * lz + m[3];
			corner[3 * c + 1] = wy;
			corner[3 * c + 2] = m[8] * lx + m[9] * ly + m[10] * lz + m[11];
			if (wy < lo) lo = wy;
			if (wy > hi) hi = wy;
		}
		if (lo >= h || hi <= h) return 0;
		// the twelve edges: pairs of corners that differ in one bit
		int n = 0;
		double mx = 0, mz = 0;
		for (int c = 0; c < 8 && n < 6; c++) {
			for (int bit = 1; bit < 8 && n < 6; bit <<= 1) {
				if ((c & bit) != 0) continue;
				int d = c | bit;
				double ya = corner[3 * c + 1], yb = corner[3 * d + 1];
				if ((ya < h) == (yb < h)) continue;
				double f = (h - ya) / (yb - ya);
				poly[3 * n] = corner[3 * c] + f * (corner[3 * d] - corner[3 * c]);
				poly[3 * n + 1] = h;
				poly[3 * n + 2] = corner[3 * c + 2] + f * (corner[3 * d + 2] - corner[3 * c + 2]);
				mx += poly[3 * n];
				mz += poly[3 * n + 2];
				n++;
			}
		}
		if (n < 3) return 0;
		mx /= n;
		mz /= n;
		for (int k = 0; k < n; k++) angle[k] = Math.atan2(poly[3 * k + 2] - mz, poly[3 * k] - mx);
		// in order round the middle (at most six corners: a plain insertion sort)
		for (int i = 1; i < n; i++) {
			double a = angle[i], x = poly[3 * i], z = poly[3 * i + 2];
			int j = i - 1;
			for (; j >= 0 && angle[j] > a; j--) {
				angle[j + 1] = angle[j];
				poly[3 * j + 3] = poly[3 * j];
				poly[3 * j + 5] = poly[3 * j + 2];
			}
			angle[j + 1] = a;
			poly[3 * j + 3] = x;
			poly[3 * j + 5] = z;
		}
		return n;
	}

	/** The area of the polygon cut() left in poly. */
	public static double area(double[] poly, int n) {
		double a = 0;
		for (int k = 0; k < n; k++) {
			int j = (k + 1) % n;
			a += poly[3 * k] * poly[3 * j + 2] - poly[3 * j] * poly[3 * k + 2];
		}
		return Math.abs(a) * 0.5;
	}
}
