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
}
