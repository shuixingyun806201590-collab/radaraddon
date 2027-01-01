package com.yourname.radaraddon.dhground;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * FAR-MESH truth (Fable 11-24): a tile's colour samples read from the world where its chunks are loaded, on the server's own
 * thread only and never loading one ({@code getChunkNow}); within BUDGET_NS a tick in all (what is over waits for the next).
 * A sample's top: the highest block that is not leaves (MOTION_BLOCKING_NO_LEAVES); leaves over it (MOTION_BLOCKING higher):
 * woods, the biome's leaf colour; water (or the ground under the sea): none, the mesh's water and sea bed do it; a snow layer
 * on it: snow; grass and plants: none (the rules' biome colours do them better than vanilla's one map green); anything else
 * its map colour (stone, sand, snow, ice, and what players built).
 */
public final class DhGroundTruth {
	private DhGroundTruth() {
	}

	public static final long BUDGET_NS = 500_000;
	/** truth8: CPU p99 0.55 ms against 0.5 (the acceptance, Fable): the thread's own CPU time stops a tick's reading at 0.4 ms too. */
	public static final long CPU_BUDGET_NS = 400_000;
	/** Samples read a tick at the most (Fable 11-24: 68 ms in one tick with the time looked at between rows): a hard cap. */
	public static final int SAMPLES_TICK = 1536;
	static int samplesTick;
	/**
	 * truth7: 35 ms at most with 1536 samples a tick at the most (a few microseconds each): wall time, which on the bench's one
	 * shared CPU takes in the client's frames too. The thread's own CPU time is kept beside it, and the most tick's samples.
	 */
	private static final java.lang.management.ThreadMXBean CPU = java.lang.management.ManagementFactory.getThreadMXBean();
	static long cpuTick, cpuAll, cpuLongest;
	static int longestSamples, cpuLongestSamples;
	private static final long[] cpuTimes = new long[1200];
	/** The last TIMES ticks' time spent (ns), for the 99th percentile. */
	private static final int TIMES = 1200;
	private static final long[] times = new long[TIMES];
	private static int timesAt, timesHad;
	/** This tick's time spent, all ticks', the ticks that spent any, the most one tick spent (ns). */
	static long spentTick, spentAll, ticks, longest;
	/** Samples read, tiles that gained truth, tiles sent again with it, tiles over the budget left for later. */
	static long samples, gained, pushed, deferred;

	static void tickStart() {
		if (spentTick > 0) {
			cpuTimes[timesAt] = cpuTick;
			cpuAll += cpuTick;
			if (cpuTick > cpuLongest) cpuLongestSamples = samplesTick;
			cpuLongest = Math.max(cpuLongest, cpuTick);
			if (spentTick > longest) longestSamples = samplesTick;
			times[timesAt] = spentTick;
			timesAt = (timesAt + 1) % TIMES;
			timesHad = Math.min(TIMES, timesHad + 1);
			ticks++;
			spentAll += spentTick;
			longest = Math.max(longest, spentTick);
		}
		spentTick = 0;
		cpuTick = 0;
		samplesTick = 0;
	}

	/** The 99th percentile of the last ticks' time that read any (ns). */
	static long p99() {
		return p99(times);
	}

	static long cpuP99() {
		return p99(cpuTimes);
	}

	private static long p99(long[] of) {
		if (timesHad == 0) return 0;
		long[] a = java.util.Arrays.copyOf(of, timesHad);
		java.util.Arrays.sort(a);
		return a[Math.min(timesHad - 1, (int) Math.floor(timesHad * 0.99))];
	}

	static boolean budget() {
		return spentTick < BUDGET_NS && cpuTick < CPU_BUDGET_NS && samplesTick < SAMPLES_TICK;
	}

	/** Whether any of tile `key`'s area lies within `r` blocks (square) of (x, z). */
	static boolean near(long key, double x, double z, double r) {
		int tier = DhGroundTile.keyTier(key);
		double size = DhGroundTile.size(tier), x0 = DhGroundTile.keyX(key) * size, z0 = DhGroundTile.keyZ(key) * size;
		return x0 - r <= x && x <= x0 + size + r && z0 - r <= z && z <= z0 + size + r;
	}

	/** Tile t's samples read now (0 where its chunk is not loaded or the top is not taken), or null if over the budget first. */
	static int[] read(ServerLevel level, DhGroundTile t) {
		if (!budget()) return null;
		long c0 = CPU.isCurrentThreadCpuTimeSupported() ? CPU.getCurrentThreadCpuTime() : 0;
		try {
			return readIn(level, t);
		} finally {
			if (c0 != 0) cpuTick += CPU.getCurrentThreadCpuTime() - c0;
		}
	}

	private static int[] readIn(ServerLevel level, DhGroundTile t) {
		long c0r = CPU.isCurrentThreadCpuTimeSupported() ? CPU.getCurrentThreadCpuTime() : 0;
		// (bench 11-24: 1.2 ms a tick on average, 68 ms at most, with the time looked at every fourth row: now every row, and
		// tiles none of whose middle samples' chunks are loaded passed over at once)
		if (!anyLoaded(level, t)) return new int[DhGroundColours.SIDE * DhGroundColours.SIDE];
		long t0 = System.nanoTime();
		int side = DhGroundColours.SIDE, sea = t.sea;
		double step = (double) t.cell() / DhGroundColours.SUB, x0 = (double) t.tx * t.size(), z0 = (double) t.tz * t.size();
		int[] out = new int[side * side];
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		long lastKey = Long.MIN_VALUE;
		LevelChunk chunk = null;
		for (int si = 0; si < side; si++) {
			for (int sj = 0; sj < side; sj++) {
				int x = (int) Math.floor(x0 + (si + 0.5) * step), z = (int) Math.floor(z0 + (sj + 0.5) * step);
				long ck = (long) (x >> 4) << 32 | ((z >> 4) & 0xFFFFFFFFL);
				if (ck != lastKey) {
					lastKey = ck;
					chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
				}
				if (chunk == null) continue;
				samples++;
				samplesTick++;
				out[si * side + sj] = sample(level, chunk, at, x, z, sea, t, si, sj);
			}
			if (spentTick + System.nanoTime() - t0 >= BUDGET_NS || samplesTick >= SAMPLES_TICK || c0r != 0 && cpuTick + CPU.getCurrentThreadCpuTime() - c0r >= CPU_BUDGET_NS) {
				// (over the budget part way: what was read is kept, the rest waits; counted)
				spentTick += System.nanoTime() - t0;
				deferred++;
				return out;
			}
		}
		spentTick += System.nanoTime() - t0;
		return out;
	}

	/** Whether any of the chunks under a 5 x 5 spread of the tile's samples is loaded (a quick look before reading it all). */
	private static boolean anyLoaded(ServerLevel level, DhGroundTile t) {
		double size = t.size(), x0 = (double) t.tx * size, z0 = (double) t.tz * size;
		for (int i = 0; i < 5; i++) for (int j = 0; j < 5; j++) {
			int x = (int) Math.floor(x0 + (i + 0.5) * size / 5), z = (int) Math.floor(z0 + (j + 0.5) * size / 5);
			if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null) return true;
		}
		return false;
	}

	private static int sample(ServerLevel level, LevelChunk chunk, BlockPos.MutableBlockPos at, int x, int z, int sea, DhGroundTile tile, int i, int j) {
		int lx = x & 15, lz = z & 15;
		// (ChunkAccess.getHeight is the top block itself, the first free one less one; truth6b: read one under the top, dirt
		// under grass and snow, a snow layer never found)
		int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, lz), free = top + 1;
		if (top < sea - 1) return 0;
		at.set(x, top, z);
		BlockState s = chunk.getBlockState(at);
		if (DhGroundTruthHeights.built(s) && top > DhGroundColours.height(tile,
				(i+.5)/DhGroundColours.SUB, (j+.5)/DhGroundColours.SUB) + 8) return 0;
		// (open water: so marked, that a frozen sea's rule (floes) does not ice it where the world has it open)
		if (!s.getFluidState().isEmpty()) return s.getFluidState().is(net.minecraft.tags.FluidTags.WATER) ? DhGroundTile.TRUTH_RGB | MapColor.WATER.col : 0;
		int leavesTop = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, lx, lz);
		if (leavesTop > top) {
			at.set(x, leavesTop, z);
			if (chunk.getBlockState(at).getBlock() instanceof LeavesBlock) return DhGroundTile.TRUTH_LEAVES;
		}
		at.set(x, free, z);
		if (chunk.getBlockState(at).is(Blocks.SNOW)) return DhGroundTile.TRUTH_RGB | MapColor.SNOW.col;
		at.set(x, top, z);
		MapColor c = s.getMapColor(level, at);
		if (c == MapColor.NONE || c == MapColor.GRASS || c == MapColor.PLANT || c == MapColor.WATER) return 0;
		return DhGroundTile.TRUTH_RGB | c.col;
	}
}
