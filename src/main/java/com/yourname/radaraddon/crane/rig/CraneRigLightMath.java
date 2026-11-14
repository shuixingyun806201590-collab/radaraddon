package com.yourname.radaraddon.crane.rig;

/**
 * RIG-7 (user 11-05: crane parts render dark): the light box of one crane part - the cells its blocks cover in the
 * current pose, one cell padded, shrunk about its centre to at most half of Create's light volume limit (the lighter
 * grows it by 2 for edge data and Create stops moving a box over the limit). Pure (no Minecraft classes). Top-level class.
 */
public final class CraneRigLightMath {

	private CraneRigLightMath() {
	}

	/**
	 * {@code lo} / {@code hi}: the part's local block cells (inclusive, relative to its pivot cell); {@code q}: its pose
	 * (local -> world about the pivot cell's centre); {@code anchor}: its pivot cell's corner in the world;
	 * {@code maxVolume}: Create's maxContraptionLightVolume. Returns {x0, y0, z0, x1, y1, z1} (whole cells, max exclusive).
	 */
	public static int[] box(int[] lo, int[] hi, double[] q, double[] anchor, int maxVolume) {
		double[] mn = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
		double[] mx = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
		for (int c = 0; c < 8; c++) {
			double lx = ((c & 1) == 0 ? lo[0] : hi[0] + 1) - 0.5;
			double ly = ((c & 2) == 0 ? lo[1] : hi[1] + 1) - 0.5;
			double lz = ((c & 4) == 0 ? lo[2] : hi[2] + 1) - 0.5;
			double[] v = CraneRigMath.rotate(q, lx, ly, lz);
			for (int k = 0; k < 3; k++) {
				double w = anchor[k] + 0.5 + v[k];
				mn[k] = Math.min(mn[k], w);
				mx[k] = Math.max(mx[k], w);
			}
		}
		int[] b = new int[6];
		for (int k = 0; k < 3; k++) {
			b[k] = (int) Math.floor(mn[k] + 1.0e-6) - 1;
			b[k + 3] = (int) Math.ceil(mx[k] - 1.0e-6) + 1;
		}
		long cap = Math.max(1L, maxVolume / 2L);
		long vol = (long) (b[3] - b[0]) * (b[4] - b[1]) * (b[5] - b[2]);
		if (vol > cap) {
			double s = Math.cbrt((double) cap / (double) vol);
			for (int k = 0; k < 3; k++) {
				int side = Math.max(1, (int) Math.floor((b[k + 3] - b[k]) * s));
				double centre = (b[k] + b[k + 3]) / 2.0;
				b[k] = (int) Math.floor(centre - side / 2.0);
				b[k + 3] = b[k] + side;
			}
		}
		return b;
	}

	/**
	 * RIG-S1 (user 11-06, crane on a VS ship: "部分会有神秘的黑色阴影"): a client has no chunk - so no light - past a ship's
	 * hull (VS sends only the ship chunks with blocks), and a light volume reading there comes out black (the wingman's
	 * same finding, WingmanContraptionLighter). Flywheel samples the volume mirror-repeated outside it, so a volume that
	 * lies only on chunks this client has lights the whole part like its nearest loaded part.
	 * <p>
	 * {@code b}: the box from {@link #box}; {@code edge}: what the lighter grows it by before reading light (Create's
	 * growBoundsForEdgeData, 2); {@code loaded}: whether this client has chunk column (x, z); {@code fallback}: a cell that
	 * is lit right (the crane base's top). Returns a box that, grown by {@code edge}, covers only loaded columns:
	 * {@code b} itself when all of grown {@code b} is loaded; else grown {@code b} cut to a rectangle of loaded columns
	 * (grown out from the loaded column nearest {@code fallback}) and shrunk back by {@code edge} (at least one cell wide,
	 * slid inside the rectangle); no loaded column at all: one cell at {@code fallback}, kept {@code edge} inside its column.
	 */
	public static int[] clampToLoaded(int[] b, int edge, java.util.function.BiPredicate<Integer, Integer> loaded, int[] fallback) {
		int gx0 = b[0] - edge, gz0 = b[2] - edge, gx1 = b[3] + edge, gz1 = b[5] + edge;
		int cx0 = Math.floorDiv(gx0, 16), cz0 = Math.floorDiv(gz0, 16), cx1 = Math.floorDiv(gx1 - 1, 16), cz1 = Math.floorDiv(gz1 - 1, 16);
		int[] seed = null;
		long best = Long.MAX_VALUE;
		boolean all = true;
		for (int cx = cx0; cx <= cx1; cx++) {
			for (int cz = cz0; cz <= cz1; cz++) {
				if (!loaded.test(cx, cz)) {
					all = false;
					continue;
				}
				long dx = cx * 16L + 8 - fallback[0], dz = cz * 16L + 8 - fallback[2];
				if (dx * dx + dz * dz < best) {
					best = dx * dx + dz * dz;
					seed = new int[] {cx, cz};
				}
			}
		}
		if (all) {
			return b.clone();
		}
		if (seed == null) {
			int fx = inside(fallback[0], edge), fz = inside(fallback[2], edge);
			return new int[] {fx, fallback[1], fz, fx + 1, fallback[1] + 1, fz + 1};
		}
		// columns [rx0, rx1] x [rz0, rz1], all loaded: grow one strip at a time while the whole strip is loaded
		int rx0 = seed[0], rx1 = seed[0], rz0 = seed[1], rz1 = seed[1];
		for (boolean grew = true; grew; ) {
			grew = false;
			if (rx0 > cx0 && strip(loaded, rx0 - 1, rx0 - 1, rz0, rz1)) {
				rx0--;
				grew = true;
			}
			if (rx1 < cx1 && strip(loaded, rx1 + 1, rx1 + 1, rz0, rz1)) {
				rx1++;
				grew = true;
			}
			if (rz0 > cz0 && strip(loaded, rx0, rx1, rz0 - 1, rz0 - 1)) {
				rz0--;
				grew = true;
			}
			if (rz1 < cz1 && strip(loaded, rx0, rx1, rz1 + 1, rz1 + 1)) {
				rz1++;
				grew = true;
			}
		}
		int[] x = cut(gx0, gx1, rx0 * 16, rx1 * 16 + 16, edge), z = cut(gz0, gz1, rz0 * 16, rz1 * 16 + 16, edge);
		return new int[] {x[0], b[1], z[0], x[1], b[4], z[1]};
	}

	private static boolean strip(java.util.function.BiPredicate<Integer, Integer> loaded, int x0, int x1, int z0, int z1) {
		for (int cx = x0; cx <= x1; cx++) {
			for (int cz = z0; cz <= z1; cz++) {
				if (!loaded.test(cx, cz)) {
					return false;
				}
			}
		}
		return true;
	}

	/** Grown span [g0, g1) cut to loaded [r0, r1) and shrunk by {@code edge}; at least one cell, kept {@code edge} inside. */
	private static int[] cut(int g0, int g1, int r0, int r1, int edge) {
		int lo = Math.max(g0, r0) + edge, hi = Math.min(g1, r1) - edge;
		if (lo < hi) {
			return new int[] {lo, hi};
		}
		int c = Math.max(r0 + edge, Math.min(r1 - edge - 1, (Math.max(g0, r0) + Math.min(g1, r1)) / 2));
		return new int[] {c, c + 1};
	}

	/** {@code v} moved to stay {@code edge} cells inside its 16-cell chunk column. */
	private static int inside(int v, int edge) {
		int c = Math.floorDiv(v, 16) * 16;
		return Math.max(c + edge, Math.min(c + 15 - edge, v));
	}
}
