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

	/** Tiles between a tile and where one is (the larger of the two axes). */
	public static int away(long key, double x, double z) {
		int tx = (int) Math.floor(x / DhGroundTile.SIZE), tz = (int) Math.floor(z / DhGroundTile.SIZE);
		return Math.max(Math.abs(DhGroundTile.keyX(key) - tx), Math.abs(DhGroundTile.keyZ(key) - tz));
	}
}
