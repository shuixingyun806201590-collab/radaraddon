package com.yourname.radaraddon.dhground;

/**
 * FAR-MESH (PL-025 7d/7e): the tiles of rough ground about the camera, ring by ring (a clipmap's nested squares): tier t is
 * wanted out to `radius[t]` blocks (the larger axis, from the camera to the tile's middle), and a tile of tier t > 0 is split
 * into its four as soon as one of them is wanted at tier t-1 (the same rule as {@link DhGroundLane#tiers}: every place once,
 * none twice, the finest tier wanted there). Tiers whose radius is 0 are left out (a camera high up has no use for the finest
 * ones: `from` is the finest drawn). Nearest first. No game types (tools/ai/test_dh_ground.py runs it as it is).
 */
public final class DhGroundRings {
	private DhGroundRings() {
	}

	/** Radius (blocks) of tier t's ring: `cells` of its cells; 0 below `from`. */
	public static double[] radii(int tiers, int from, int cells) {
		double[] r = new double[tiers];
		for (int t = from; t < tiers; t++) r[t] = (double) DhGroundTile.cell(t) * cells;
		return r;
	}

	public static long[] tiers(double x, double z, double[] radius) {
		int top = Math.min(radius.length, DhGroundTile.TIERS) - 1;
		if (top < 0 || !(radius[top] > 0)) return new long[0];
		double size = DhGroundTile.size(top);
		int reach = (int) Math.ceil(radius[top] / size) + 1, cx = (int) Math.floor(x / size), cz = (int) Math.floor(z / size);
		Rings r = new Rings(x, z, radius);
		for (int i = -reach; i <= reach; i++) for (int j = -reach; j <= reach; j++) {
			long key = DhGroundTile.key(top, cx + i, cz + j);
			if (r.in(key) || r.split(key)) r.emit(key);
		}
		java.util.Arrays.sort(r.ranked, 0, r.n);
		long[] out = new long[r.n];
		for (int k = 0; k < r.n; k++) out[k] = r.keys[(int) (r.ranked[k] & 0xFFFFFFFFL)];
		return out;
	}

	private static final class Rings {
		final double x, z;
		final double[] radius;
		long[] keys = new long[256], ranked = new long[256];
		int n;

		Rings(double x, double z, double[] radius) {
			this.x = x;
			this.z = z;
			this.radius = radius;
		}

		double away(long key) {
			int t = DhGroundTile.keyTier(key);
			return Math.max(Math.abs(DhGroundTile.centre(t, DhGroundTile.keyX(key)) - x), Math.abs(DhGroundTile.centre(t, DhGroundTile.keyZ(key)) - z));
		}

		boolean in(long key) {
			return away(key) <= radius[DhGroundTile.keyTier(key)];
		}

		boolean split(long key) {
			if (DhGroundTile.keyTier(key) == 0) return false;
			for (int k = 0; k < 4; k++) {
				long c = DhGroundTile.child(key, k);
				if (in(c) || split(c)) return true;
			}
			return false;
		}

		void emit(long key) {
			if (split(key)) {
				for (int k = 0; k < 4; k++) emit(DhGroundTile.child(key, k));
				return;
			}
			if (n == keys.length) {
				keys = java.util.Arrays.copyOf(keys, n * 2);
				ranked = java.util.Arrays.copyOf(ranked, n * 2);
			}
			keys[n] = key;
			ranked[n] = (long) Math.min(0x7FFFFFF, away(key)) << 32 | n;
			n++;
		}
	}
}
