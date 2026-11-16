package com.yourname.radaraddon.airc.client;

import com.yourname.radaraddon.airc.AircPortal;
import com.yourname.radaraddon.airc.AircTopology;

/**
 * AIRC-4: the water pouring through one opening, as shapes in the world: the part of the opening the water stands in on the
 * side it comes from and is not met by water on the side it goes to, and how far it then falls (to the water below, or to the
 * floor under the opening). A mutable holder the drawing and the spray both fill; nothing is allocated.
 */
final class AircLeakShape {
	/** The pouring part of the opening: up to eight corners (world x y z), in order round it. */
	final double[] wet = new double[24];
	int corners;
	/** The unit normal of the opening towards the side the water goes to, in the world. */
	double nx, ny, nz;
	/** The world height the water falls to, and the height of the lowest point of the pouring part. */
	double landY, lowY;
	/** The opening lies flat (a hatch) and the water goes down through it. */
	boolean floor;
	/** The shipyard cell on the side the water goes to (for the light there). */
	int cellX, cellY, cellZ;
	private final double[] ring = new double[24], next = new double[24];

	/**
	 * Fills the holder for opening `portal` of t, through which `flow` m3/s pass from its side a to its side b (negative: from
	 * b to a), the ship lying by the shipyard-to-world map m, the pools' water at the world heights `surface` (negative
	 * infinity: none, positive infinity: full) and the sea at seaY (NaN: none). False: nothing pours there to be seen.
	 */
	boolean compute(AircTopology t, int portal, float flow, double[] m, double[] surface, double seaY) {
		if (portal < 0 || portal >= t.portals.length || !(Math.abs(flow) > 0.02f)) return false;
		AircPortal p = t.portals[portal];
		int from = flow > 0 ? p.a : p.b, to = flow > 0 ? p.b : p.a;
		double sign = flow > 0 ? 1 : -1;
		double highWater = from < 0 ? seaY : surface[t.unitPool[from]];
		double lowWater = to < 0 ? seaY : surface[t.unitPool[to]];
		if (Double.isNaN(highWater)) return false;
		if (Double.isNaN(lowWater)) lowWater = Double.NEGATIVE_INFINITY;
		// the opening's corners, round it
		int axis = p.axis;
		for (int c = 0; c < 4; c++) {
			double u = c == 0 || c == 3 ? p.u0 : p.u1, v = c < 2 ? p.v0 : p.v1;
			double lx = (axis == 0 ? p.plane : u) + t.ox, ly = (axis == 1 ? p.plane : axis == 0 ? u : v) + t.oy, lz = (axis == 2 ? p.plane : v) + t.oz;
			ring[3 * c] = m[0] * lx + m[1] * ly + m[2] * lz + m[3];
			ring[3 * c + 1] = m[4] * lx + m[5] * ly + m[6] * lz + m[7];
			ring[3 * c + 2] = m[8] * lx + m[9] * ly + m[10] * lz + m[11];
		}
		nx = sign * m[axis];
		ny = sign * m[4 + axis];
		nz = sign * m[8 + axis];
		floor = Math.abs(ny) >= 0.7;
		// a hatch the water would have to rise through: it wells up, it does not pour
		if (floor && ny > 0) return false;
		// between the water it comes from (above which the opening is dry) and the water it meets (below which nothing pours)
		int n = clip(ring, 4, next, highWater, false);
		n = clip(next, n, wet, lowWater, true);
		if (n < 3) return false;
		corners = n;
		double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
		for (int k = 0; k < n; k++) {
			low = Math.min(low, wet[3 * k + 1]);
			high = Math.max(high, wet[3 * k + 1]);
		}
		if (!floor && high - low < 0.01) return false;
		lowY = low;
		// the cell just through the opening, and from it straight down (by the ship's axis nearest to the world's down) to the floor
		double cu = 0.5 * (p.u0 + p.u1), cv = 0.5 * (p.v0 + p.v1), cp = p.plane + 0.5 * sign;
		double gx = axis == 0 ? cp : cu, gy = axis == 1 ? cp : axis == 0 ? cu : cv, gz = axis == 2 ? cp : cv;
		int ix = (int) Math.floor(gx), iy = (int) Math.floor(gy), iz = (int) Math.floor(gz);
		cellX = ix + t.ox;
		cellY = iy + t.oy;
		cellZ = iz + t.oz;
		double floorY;
		if (to < 0) floorY = Double.isNaN(seaY) ? low - 10 : Math.min(seaY, low);
		else {
			int down = Math.abs(m[4]) >= Math.abs(m[5]) && Math.abs(m[4]) >= Math.abs(m[6]) ? 0 : Math.abs(m[5]) >= Math.abs(m[6]) ? 1 : 2;
			int step = m[4 + down] > 0 ? -1 : 1, d = 0;
			while (d < 64 && t.unitAt(ix + (down == 0 ? (d + 1) * step : 0), iy + (down == 1 ? (d + 1) * step : 0), iz + (down == 2 ? (d + 1) * step : 0)) >= 0) d++;
			double face = (down == 0 ? ix : down == 1 ? iy : iz) + (step < 0 ? -d : d + 1);
			double lx = (down == 0 ? face : gx) + t.ox, ly = (down == 1 ? face : gy) + t.oy, lz = (down == 2 ? face : gz) + t.oz;
			floorY = m[4] * lx + m[5] * ly + m[6] * lz + m[7];
		}
		landY = Math.max(Math.max(floorY, lowWater), low - 24);
		return landY < low - 0.02 || high - low >= 0.01;
	}

	/** Keeps of a polygon the part under the height y (or over it): the usual clipping by one plane. */
	private static int clip(double[] in, int n, double[] out, double y, boolean keepAbove) {
		if (n < 3) return 0;
		if (Double.isInfinite(y)) {
			// nothing is cut off, or all of it
			if ((y > 0) == keepAbove) return 0;
			System.arraycopy(in, 0, out, 0, 3 * n);
			return n;
		}
		int count = 0;
		for (int k = 0; k < n && count < 8; k++) {
			int j = (k + 1) % n;
			double ya = in[3 * k + 1], yb = in[3 * j + 1];
			boolean ia = keepAbove ? ya >= y : ya <= y, ib = keepAbove ? yb >= y : yb <= y;
			if (ia) {
				out[3 * count] = in[3 * k];
				out[3 * count + 1] = ya;
				out[3 * count++ + 2] = in[3 * k + 2];
			}
			if (ia != ib && count < 8) {
				double f = (y - ya) / (yb - ya);
				out[3 * count] = in[3 * k] + f * (in[3 * j] - in[3 * k]);
				out[3 * count + 1] = y;
				out[3 * count++ + 2] = in[3 * k + 2] + f * (in[3 * j + 2] - in[3 * k + 2]);
			}
		}
		return count;
	}
}
