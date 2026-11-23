package com.yourname.radaraddon.dhground;

/**
 * PL-024 B: which tiles of rough ground one that flies wants, and in what order. No game types
 * (tools/ai/test_dh_ground.py runs it as it is).
 * <p>
 * A lane along the way it goes: from one tile's length behind to `ahead` in front, `half` to either side. Every tile
 * whose middle lies in that lane, whichever way the lane runs across the grid (rows and columns laid along the lane
 * and rounded to tiles would name some tiles twice and leave holes when it runs askew). Nearest first, and at the same
 * distance ahead from the middle outwards: when not everything can be had in time, what is had is under and straight
 * in front of the aircraft.
 */
public final class DhGroundLane {
	private DhGroundLane() {
	}

	/** The tiles' keys ({@link DhGroundTile#key}), in the order they are wanted; none twice. Empty when it does not move. */
	public static long[] wanted(double x, double z, double vx, double vz, int half, int ahead) {
		double v = Math.sqrt(vx * vx + vz * vz);
		if (!(v > 1e-6) || half < 0 || ahead < 0) return new long[0];
		double ux = vx / v, uz = vz / v, size = DhGroundTile.SIZE;
		// in tiles, with the aircraft's own place in its tile kept: the lane moves with it, not from tile to tile
		double px = x / size, pz = z / size;
		int reach = ahead + half + 2, cx = (int) Math.floor(px), cz = (int) Math.floor(pz), n = 0;
		long[] ranked = new long[(2 * reach + 1) * (2 * reach + 1)];
		for (int i = -reach; i <= reach; i++) {
			for (int j = -reach; j <= reach; j++) {
				double dx = cx + i + 0.5 - px, dz = cz + j + 0.5 - pz, along = dx * ux + dz * uz, side = -dx * uz + dz * ux;
				if (along < -1.5 || along > ahead + 0.5 || Math.abs(side) > half + 0.5) continue;
				// by the row ahead, then by how far to the side; the place in the square it was found in tells them apart
				long rank = (long) (Math.floor(along + 1.5) * 64 + Math.min(63, Math.floor(Math.abs(side) * 2)));
				ranked[n++] = rank << 32 | (long) (i + reach) << 16 | (j + reach);
			}
		}
		java.util.Arrays.sort(ranked, 0, n);
		long[] out = new long[n];
		for (int k = 0; k < n; k++) out[k] = DhGroundTile.key(cx + (int) (ranked[k] >> 16 & 0xFFFF) - reach, cz + (int) (ranked[k] & 0xFFFF) - reach);
		return out;
	}

	/**
	 * DH-B2-P2: the tiles of all tiers wanted, nearest first; none twice and no place twice. `ahead[t]` and `half[t]` are
	 * blocks (tier t's lane: from 1.5 of its tiles behind to `ahead[t]` and half a tile in front, `half[t]` and half a tile
	 * to either side, tiles counted by their middles, as in {@link #wanted}); the lanes are meant to grow with the tier.
	 * <p>
	 * A tile of the top tier is wanted when its middle is in that tier's lane. Any tile of tier t > 0 one of whose four
	 * (tier t-1) has its middle in the lane of t-1, or is itself split so, is split: its four are wanted instead (each
	 * split further or not, by the same rule). So the land is covered once: a tile is either drawn or split into four that
	 * cover it exactly; and the finer lanes are all of the finest tier wanted there, plus at most part of a coarser tile
	 * more at their edges.
	 */
	public static long[] tiers(double x, double z, double vx, double vz, double[] ahead, double[] half) {
		double v = Math.sqrt(vx * vx + vz * vz);
		int top = DhGroundTile.TIERS - 1;
		if (!(v > 1e-6) || ahead.length < DhGroundTile.TIERS || half.length < DhGroundTile.TIERS) return new long[0];
		double ux = vx / v, uz = vz / v, size = DhGroundTile.size(top);
		int reach = (int) Math.ceil((ahead[top] + half[top]) / size) + 2, cx = (int) Math.floor(x / size), cz = (int) Math.floor(z / size);
		int[] n = {0};
		Lanes lanes = new Lanes(x, z, ux, uz, ahead, half);
		for (int i = -reach; i <= reach; i++) {
			for (int j = -reach; j <= reach; j++) {
				long key = DhGroundTile.key(top, cx + i, cz + j);
				if (!lanes.in(key) && !lanes.split(key)) continue;
				lanes.emit(key, n);
			}
		}
		long[] keys = lanes.keys, ranked = lanes.ranked;
		java.util.Arrays.sort(ranked, 0, n[0]);
		long[] out = new long[n[0]];
		for (int k = 0; k < n[0]; k++) out[k] = keys[(int) (ranked[k] & 0xFFFFFFFFL)];
		return out;
	}

	/** The lanes of one moment, and what is wanted of them so far (see {@link #tiers}). */
	private static final class Lanes {
		final double x, z, ux, uz;
		final double[] ahead, half;
		long[] keys = new long[256], ranked = new long[256];

		Lanes(double x, double z, double ux, double uz, double[] ahead, double[] half) {
			this.x = x;
			this.z = z;
			this.ux = ux;
			this.uz = uz;
			this.ahead = ahead;
			this.half = half;
		}

		/** Is the tile's middle in its tier's lane? */
		boolean in(long key) {
			int t = DhGroundTile.keyTier(key);
			double size = DhGroundTile.size(t), dx = DhGroundTile.centre(t, DhGroundTile.keyX(key)) - x, dz = DhGroundTile.centre(t, DhGroundTile.keyZ(key)) - z;
			double along = dx * ux + dz * uz, side = -dx * uz + dz * ux;
			return along >= -1.5 * size && along <= ahead[t] + 0.5 * size && Math.abs(side) <= half[t] + 0.5 * size;
		}

		/** Is it split into the four of the tier below? */
		boolean split(long key) {
			if (DhGroundTile.keyTier(key) == 0) return false;
			for (int k = 0; k < 4; k++) {
				long c = DhGroundTile.child(key, k);
				if (in(c) || split(c)) return true;
			}
			return false;
		}

		void emit(long key, int[] n) {
			if (split(key)) {
				for (int k = 0; k < 4; k++) emit(DhGroundTile.child(key, k), n);
				return;
			}
			if (n[0] == keys.length) {
				keys = java.util.Arrays.copyOf(keys, n[0] * 2);
				ranked = java.util.Arrays.copyOf(ranked, n[0] * 2);
			}
			// nearest first: by rows of tier 0's length along the way (behind counts twice), then by how far to the side (in half rows)
			int t = DhGroundTile.keyTier(key);
			double dx = DhGroundTile.centre(t, DhGroundTile.keyX(key)) - x, dz = DhGroundTile.centre(t, DhGroundTile.keyZ(key)) - z;
			double along = dx * ux + dz * uz, side = -dx * uz + dz * ux;
			long row = (long) Math.min(4095, Math.floor((along >= 0 ? along : -2 * along) / DhGroundTile.SIZE)), aside = (long) Math.min(255, Math.floor(Math.abs(side) / (DhGroundTile.SIZE / 2)));
			keys[n[0]] = key;
			ranked[n[0]] = row << 44 | aside << 36 | n[0];
			n[0]++;
		}
	}

	/** Blocks between where one is and the nearest edge of a tile of any tier (the larger of the two axes; 0 inside it). */
	public static double far(long key, double x, double z) {
		int t = DhGroundTile.keyTier(key);
		double size = DhGroundTile.size(t), x0 = DhGroundTile.keyX(key) * size, z0 = DhGroundTile.keyZ(key) * size;
		double dx = Math.max(0, Math.max(x0 - x, x - (x0 + size))), dz = Math.max(0, Math.max(z0 - z, z - (z0 + size)));
		return Math.max(dx, dz);
	}

	/** Tiles between a tile and where one is (the larger of the two axes). */
	public static int away(long key, double x, double z) {
		int tx = (int) Math.floor(x / DhGroundTile.SIZE), tz = (int) Math.floor(z / DhGroundTile.SIZE);
		return Math.max(Math.abs(DhGroundTile.keyX(key) - tx), Math.abs(DhGroundTile.keyZ(key) - tz));
	}
}
