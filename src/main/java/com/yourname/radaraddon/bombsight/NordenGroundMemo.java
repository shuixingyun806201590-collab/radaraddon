package com.yourname.radaraddon.bombsight;

import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * PERF-4: the Norden sight's ground under a far impact point without loading the column (spark k4o903l3G9: groundY's getHeight
 * waited in getChunkBlocking, 0.43 % of the server thread, the CCIP point often 1-2 km ahead of the bomber). A loaded column is
 * read and remembered; an unloaded one answers the height last read there (same level), else NaN, which the ballistics already
 * take as "unknown ground" (sea-level fallback, solution marked estimated). Direct-mapped, server thread only, no allocation.
 * Top-level (BE tick path).
 */
final class NordenGroundMemo {
	private static final int SIZE = 4096, MASK = SIZE - 1;
	private static final long[] COLUMN = new long[SIZE];
	private static final int[] LEVEL = new int[SIZE];
	private static final int[] HEIGHT = new int[SIZE];
	private static final boolean[] USED = new boolean[SIZE];

	private NordenGroundMemo() {}

	static double groundY(ServerLevel sl, int bx, int bz) {
		long column = (long) bx << 32 | (bz & 0xffffffffL);
		int lvl = System.identityHashCode(sl);
		int i = slot(column, lvl);
		int h = LoadedBlocks.height(sl, Heightmap.Types.MOTION_BLOCKING, bx, bz);
		if (h != LoadedBlocks.NOT_LOADED) {
			COLUMN[i] = column;
			LEVEL[i] = lvl;
			HEIGHT[i] = h;
			USED[i] = true;
			return h;
		}
		return USED[i] && COLUMN[i] == column && LEVEL[i] == lvl ? HEIGHT[i] : Double.NaN;
	}

	/** Forget everything (tests; a world switch never matches anyway: the level identity is part of the key). */
	static void clear() {
		java.util.Arrays.fill(USED, false);
	}

	private static int slot(long column, int lvl) {
		long h = column * 0x9E3779B97F4A7C15L + lvl;
		return (int) (h ^ (h >>> 29)) & MASK;
	}
}
