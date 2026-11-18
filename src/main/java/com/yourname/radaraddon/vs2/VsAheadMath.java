package com.yourname.radaraddon.vs2;

/**
 * VSPEED-2, the part without the game: which chunk columns a moving hull is about to need, and which sections of a
 * column it can reach. No Minecraft or VS types (tested offline).
 */
public final class VsAheadMath {
	private VsAheadMath() {
	}

	/** A column's key, as ChunkPos.asLong. */
	public static long key(int cx, int cz) {
		return (long) cx & 0xFFFFFFFFL | ((long) cz & 0xFFFFFFFFL) << 32;
	}

	public static int keyX(long key) {
		return (int) key;
	}

	public static int keyZ(long key) {
		return (int) (key >> 32);
	}

	/**
	 * The columns the hull's box (world x, z; `pad` blocks added all round) lies over now and will lie over while it
	 * goes on with the velocity (vx, vz) for `seconds`, the way ahead taken between `least` and `most` blocks long: into
	 * `out`, the nearest first, none twice, `out.length` at the most. Returns how many. Every column the box touches on
	 * its way is in it: one left out is a wall the hull runs into (a lane of the middle column alone was tried by
	 * VSPEED-1: the hull's side lay on a chunk border and it was stopped 509 times in two minutes).
	 */
	public static int lane(double minX, double minZ, double maxX, double maxZ, double vx, double vz, double seconds, double least, double most, double pad, long[] out) {
		double speed = Math.sqrt(vx * vx + vz * vz);
		double ahead = Math.min(Math.max(speed * seconds, least), most);
		double ux = speed > 1.0e-9 ? vx / speed : 0, uz = speed > 1.0e-9 ? vz / speed : 0;
		// steps of half a chunk at the most: the box moved by less than a chunk between two of them misses no column
		int steps = Math.max(1, (int) Math.ceil(ahead / 8.0));
		int n = 0;
		for (int s = 0; s <= steps && n < out.length; s++) {
			double d = ahead * s / steps, ox = ux * d, oz = uz * d;
			int x0 = floorDiv16(minX - pad + ox), x1 = floorDiv16(maxX + pad + ox), z0 = floorDiv16(minZ - pad + oz), z1 = floorDiv16(maxZ + pad + oz);
			for (int cx = x0; cx <= x1 && n < out.length; cx++) {
				for (int cz = z0; cz <= z1 && n < out.length; cz++) {
					long k = key(cx, cz);
					boolean seen = false;
					// (the same column comes again only from the last few steps: looked for from the end, and not far)
					for (int i = n - 1, back = 0; i >= 0 && back < 4 * (x1 - x0 + 1) * (z1 - z0 + 1) + 8; i--, back++) {
						if (out[i] == k) {
							seen = true;
							break;
						}
					}
					if (!seen) out[n++] = k;
				}
			}
		}
		return n;
	}

	private static int floorDiv16(double v) {
		return (int) Math.floor(v) >> 4;
	}

	/**
	 * The lowest section (y >> 4) a hull between the heights minY and maxY, rising or falling with vy, can come to in
	 * `seconds`, with `spare` blocks to spare; never under `floor`.
	 */
	public static int lowestSection(double minY, double vy, double seconds, double spare, int floor) {
		double low = minY - spare + Math.min(vy, 0) * seconds;
		return Math.max(floor, (int) Math.floor(low) >> 4);
	}

	/** The first section wholly over a ground that stands no higher than `ground`, with `margin` blocks over it. */
	public static int firstEmptySection(int ground, int margin) {
		return (ground + margin >> 4) + 1;
	}
}
