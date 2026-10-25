package com.yourname.radaraddon.ai;

import java.util.LinkedHashSet;

/**
 * Which chunks an AI hull needs as VS physics terrain (10-25: AI aircraft slowed or stopped at the edge of loaded chunks, only that
 * aircraft, world running normally). VS 2.3 {@code MixinServerLevel.postTick} only loads terrain into physics for chunks that are a key
 * of the DistanceManager ticket map; a region ticket puts only its centre chunk there. So each chunk listed here gets its own radius-1
 * ticket in {@link AiFarKeep}: the 3x3 round the hull, then a corridor three chunks wide along the velocity, {@code speed * AHEAD_S}
 * long (at least MIN_AHEAD, at most MAX_AHEAD). Near chunks come first, so a cut list keeps what the hull reaches first.
 * MAX_AHEAD = AiFarKeep.LEAD_MAX: the lead ticket already loads that far, so the corridor keys chunks rather than generating more
 * (spark 10-25: chunk loading / generation was already the largest part of the server tick).
 * Pure (no Minecraft types) so tools/ai/test_ai_terrain_tickets.py can run it. Top-level class, no nested types.
 */
public final class AiTerrainChunks {

	public static final int MAX = 96;
	static final double AHEAD_S = 2.0, MIN_AHEAD = 32.0, MAX_AHEAD = 256.0, MOVING = 2.0, STEP = 8.0, SIDE = 16.0;

	private AiTerrainChunks() {}

	/** x, z world blocks; vx, vz blocks per second. Packed chunk positions (as ChunkPos.asLong), near first, at most max. */
	public static long[] select(double x, double z, double vx, double vz, int max) {
		LinkedHashSet<Long> out = new LinkedHashSet<>();
		int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
		out.add(pack(cx, cz));
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) out.add(pack(cx + dx, cz + dz));
		double v = Math.hypot(vx, vz);
		if (Double.isFinite(v) && v >= MOVING) {
			double ux = vx / v, uz = vz / v, reach = Math.min(MAX_AHEAD, Math.max(MIN_AHEAD, v * AHEAD_S));
			for (double s = STEP; s <= reach && out.size() < max; s += STEP) {
				double px = x + ux * s, pz = z + uz * s;
				add(out, px, pz);
				add(out, px - uz * SIDE, pz + ux * SIDE);
				add(out, px + uz * SIDE, pz - ux * SIDE);
			}
		}
		long[] r = new long[Math.min(max, out.size())];
		int i = 0;
		for (long p : out) {
			if (i == r.length) break;
			r[i++] = p;
		}
		return r;
	}

	/** Same packing as {@code ChunkPos.asLong}. */
	public static long pack(int cx, int cz) {
		return (long) cx & 0xFFFFFFFFL | ((long) cz & 0xFFFFFFFFL) << 32;
	}

	public static int x(long p) {
		return (int) (p & 0xFFFFFFFFL);
	}

	public static int z(long p) {
		return (int) (p >>> 32 & 0xFFFFFFFFL);
	}

	private static void add(LinkedHashSet<Long> out, double px, double pz) {
		out.add(pack((int) Math.floor(px) >> 4, (int) Math.floor(pz) >> 4));
	}
}
