package com.yourname.radaraddon.dhground;

/**
 * FAR-MESH (PL-025 7d/7e): the tiles of rough ground about the camera, ring by ring (a clipmap's nested squares): tier t is
 * wanted out to `radius[t]` blocks (the larger axis, from the camera to the tile's middle), and a tile of tier t > 0 is split
 * into its four as soon as one of them is wanted at tier t-1 (the same rule as {@link DhGroundLane#tiers}: every place once,
 * none twice, the finest tier wanted there). Tiers whose radius is 0 are left out (a camera high up has no use for the finest
 * ones: `from` is the finest drawn). Nearest first. No game types (tools/ai/test_dh_ground.py runs it as it is).
 */
public final class DhGroundRings {
	// Mixed microbenchmark results: retain the established path until matched game measurements.
	private static final boolean LEGACY_SPLIT = !Boolean.getBoolean("radar.farmesh.opt.exactRingSplit")
		|| Boolean.getBoolean("radar.farmesh.opt.legacyRingSplit");
	private DhGroundRings() {
	}

	/** Radius (blocks) of tier t's ring: `cells` of its cells; 0 below `from`. */
	public static double[] radii(int tiers, int from, int cells) {
		double[] r = new double[tiers];
		for (int t = from; t < tiers; t++) r[t] = (double) DhGroundTile.cell(t) * cells;
		return r;
	}

	public static long[] tiers(double x, double z, double[] radius) {
		return tiers(x,z,radius,LEGACY_SPLIT);
	}

	static long[] tiers(double x, double z, double[] radius, boolean legacy) {
		int top = Math.min(radius.length, DhGroundTile.TIERS) - 1;
		if (top < 0 || !(radius[top] > 0)) return new long[0];
		double size = DhGroundTile.size(top);
		int reach = (int) Math.ceil(radius[top] / size) + 1, cx = (int) Math.floor(x / size), cz = (int) Math.floor(z / size);
		Rings r = new Rings(x, z, radius, legacy);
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
		final boolean legacy;
		/** The largest radius of the tiers finer than t (stutter 11-24: split() was a walk of the whole tree under a tile, 4^8 tiles for each of the top tier's, some 200 ms every half second on the client thread). */
		final double[] finer;
		long[] keys = new long[256], ranked = new long[256];
		int n;

		Rings(double x, double z, double[] radius, boolean legacy) {
			this.legacy = legacy;
			this.x = x;
			this.z = z;
			this.radius = radius;
			finer = new double[radius.length + 1];
			for (int t = 1; t <= radius.length; t++) finer[t] = Math.max(finer[t - 1], radius[t - 1]);
		}

		double away(long key) {
			int t = DhGroundTile.keyTier(key);
			return Math.max(Math.abs(DhGroundTile.centre(t, DhGroundTile.keyX(key)) - x), Math.abs(DhGroundTile.centre(t, DhGroundTile.keyZ(key)) - z));
		}

		boolean in(long key) {
			return away(key) <= radius[DhGroundTile.keyTier(key)];
		}

		boolean split(long key) {
			int t = DhGroundTile.keyTier(key);
			if (t == 0) return false;
			if (legacy || !Double.isFinite(x) || !Double.isFinite(z)) return recursiveSplit(key);
			// Every descendant centre lies on a uniform grid inside this square.
			// A finer tier intersects the Chebyshev radius iff its nearest centre does.
			// Encoded coordinates wrap at 30 bits; retain the original walk there.
			long span = 1L << t;
			long tx = DhGroundTile.keyX(key) * span, tz = DhGroundTile.keyZ(key) * span;
			if (tx < -(1L << 29) || tz < -(1L << 29)
				|| tx + span > (1L << 29) || tz + span > (1L << 29)) return recursiveSplit(key);
			double sx = DhGroundTile.keyX(key) * (double) DhGroundTile.size(t);
			double sz = DhGroundTile.keyZ(key) * (double) DhGroundTile.size(t);
			double size = DhGroundTile.size(t);
			if (Math.max(Math.max(0, Math.max(sx-x,x-(sx+size))), Math.max(0, Math.max(sz-z,z-(sz+size)))) > finer[t]) return false;
			for (int f = t - 1; f >= 0; f--) {
				double step = DhGroundTile.size(f);
				int count = 1 << (t - f);
				double ix = Math.max(0, Math.min(count - 1, Math.floor((x - sx) / step)));
				double iz = Math.max(0, Math.min(count - 1, Math.floor((z - sz) / step)));
				double dx = nearest(sx, step, count, ix, x);
				double dz = nearest(sz, step, count, iz, z);
				if (Math.max(dx, dz) <= radius[f]) return true;
			}
			return false;
		}

		// Check adjacent centres as well, to protect exact boundary comparisons from
		// rounding in (position - origin) / step.
		private static double nearest(double origin,double step,int count,double i,double position) {
			double d=Math.abs(origin+(i+0.5)*step-position);
			if(i>0) d=Math.min(d,Math.abs(origin+(i-0.5)*step-position));
			if(i<count-1) d=Math.min(d,Math.abs(origin+(i+1.5)*step-position));
			return d;
		}

		boolean recursiveSplit(long key) {
			int t = DhGroundTile.keyTier(key);
			if (t == 0) return false;
			// (no tile under this one can be in: every middle under it is inside its square, and the square is farther from the
			// camera than any finer tier reaches; exact, the same tiles as the full walk)
			double size = DhGroundTile.size(t), sx = DhGroundTile.keyX(key) * size, sz = DhGroundTile.keyZ(key) * size;
			double dx = Math.max(0, Math.max(sx - x, x - (sx + size))), dz = Math.max(0, Math.max(sz - z, z - (sz + size)));
			if (Math.max(dx, dz) > finer[Math.min(t, radius.length)]) return false;
			for (int k = 0; k < 4; k++) {
				long c = DhGroundTile.child(key, k);
				if (in(c) || recursiveSplit(c)) return true;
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
