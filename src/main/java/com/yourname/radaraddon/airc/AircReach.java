package com.yourname.radaraddon.airc;

/**
 * AIRC-3, first rule of flooding (until the flow network is in): which pools the sea has a way into, as the ship lies now. A
 * pool with an opening to the outside that is under water is reached, the water standing as high as outside that opening; from
 * a reached pool the water goes on through every opening whose lowest corner lies under that height. No Minecraft types: the
 * game side says how high the water stands outside each opening.
 */
public final class AircReach {
	private AircReach() {
	}

	/**
	 * The world place of a point of an opening: (u, v) on its rectangle, `out` cells off its plane, through the ship's
	 * shipyard-to-world map m (three rows of x y z and a constant); into w.
	 */
	public static void point(AircTopology t, AircPortal p, double u, double v, double out, double[] m, double[] w) {
		double gx, gy, gz;
		if (p.axis == 0) {
			gx = p.plane + out;
			gy = u;
			gz = v;
		} else if (p.axis == 1) {
			gx = u;
			gy = p.plane + out;
			gz = v;
		} else {
			gx = u;
			gy = v;
			gz = p.plane + out;
		}
		double lx = gx + t.ox, ly = gy + t.oy, lz = gz + t.oz;
		w[0] = m[0] * lx + m[1] * ly + m[2] * lz + m[3];
		w[1] = m[4] * lx + m[5] * ly + m[6] * lz + m[7];
		w[2] = m[8] * lx + m[9] * ly + m[10] * lz + m[11];
	}

	/** The world height of the lowest corner of an opening, `out` cells off its plane; w is left at that corner. */
	public static double lowest(AircTopology t, AircPortal p, double out, double[] m, double[] w) {
		double low = Double.POSITIVE_INFINITY, bx = 0, bz = 0;
		for (int c = 0; c < 4; c++) {
			point(t, p, (c & 1) == 0 ? p.u0 : p.u1, (c & 2) == 0 ? p.v0 : p.v1, out, m, w);
			if (w[1] < low) {
				low = w[1];
				bx = w[0];
				bz = w[2];
			}
		}
		w[0] = bx;
		w[1] = low;
		w[2] = bz;
		return low;
	}

	/** Which side of an opening to the outside is the outside: half a cell off its plane, with this sign. */
	public static double outside(AircPortal p) {
		return p.a == AircPortal.EXTERIOR ? -0.5 : 0.5;
	}

	/**
	 * Per pool: reached by the sea. outsideTop[i] = how high the water stands outside opening i (world height), NaN where
	 * opening i does not lead outside or is not under water.
	 */
	public static boolean[] reached(AircTopology t, double[] toWorld, double[] outsideTop) {
		final int pools = t.pools();
		boolean[] wet = new boolean[pools];
		double[] surface = new double[pools];
		int[] queue = new int[pools];
		int head = 0, tail = 0;
		for (int i = 0; i < t.portals.length; i++) {
			AircPortal p = t.portals[i];
			double top = outsideTop[i];
			if (!p.exterior() || Double.isNaN(top)) continue;
			int unit = p.a == AircPortal.EXTERIOR ? p.b : p.a;
			if (unit < 0) continue;
			int q = t.unitPool[unit];
			if (!wet[q]) {
				wet[q] = true;
				surface[q] = top;
				queue[tail++] = q;
			} else if (top > surface[q]) surface[q] = top;
		}
		double[] w = new double[3];
		while (head < tail) {
			int q = queue[head++];
			for (int unit : t.poolUnits[q]) {
				for (int pi : t.unitPortals[unit]) {
					AircPortal p = t.portals[pi];
					if (p.exterior()) continue;
					int other = t.unitPool[p.a == unit ? p.b : p.a];
					if (other == q || wet[other]) continue;
					if (lowest(t, p, 0, toWorld, w) >= surface[q]) continue;
					wet[other] = true;
					surface[other] = surface[q];
					queue[tail++] = other;
				}
			}
		}
		return wet;
	}
}
