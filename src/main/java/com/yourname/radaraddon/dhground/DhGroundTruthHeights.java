package com.yourname.radaraddon.dhground;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * FM2-1b (11-25): true heights (L0) of the mesh's sample columns, read from the loaded world on the server thread (never
 * loading a chunk: getChunkNow), within DhGroundTruth's budget, by DhGroundSurfaceRule. A world's columns kept by place
 * (WORLDS' own map: server thread), the farthest let go a batch at a time; every column read again after REREAD_TICKS (blocks
 * change). What a player has tiles for is sent to it as columns (DhGroundTruthPacket), and laid into the tiles sent to it
 * (overlay).
 */
public final class DhGroundTruthHeights {
	private DhGroundTruthHeights() {
	}

	/** Blocks scanned down from the top of a column at the most. */
	static final int SCAN = 160;
	/** Ticks after which a column is read again. */
	static final int REREAD_TICKS = 600;
	/** Columns kept in a world at the most. */
	static final int KEPT = 400_000;
	static long read, changed;

	/** A column kept: ground, water (DhGroundSurfaceRule.NO_WATER: none), flags, the tick it was read. */
	record Kept(int ground, int water, int flags, long at) {
	}

	/** The world's columns by place (x << 32 | z). */
	static final class Store {
		final Map<Long, Kept> columns = new HashMap<>();

		Kept get(int x, int z) {
			return columns.get(key(x, z));
		}
	}

	static long key(int x, int z) {
		return (long) x << 32 | (z & 0xFFFFFFFFL);
	}

	/** Column (x, z) read now if its chunk is loaded and the budget allows: null else. */
	static int[] read(ServerLevel level, int x, int z) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) return null;
		int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15), floor = Math.max(level.getMinBuildHeight(), top - SCAN);
		int[] bottom = new int[24], tops = new int[24], kind = new int[24];
		int n = 0;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, 0, z);
		// (the air over the top first, then the runs down to `floor`; the last run reaches down to it)
		bottom[0] = top + 1;
		tops[0] = level.getMaxBuildHeight();
		kind[0] = DhGroundSurfaceRule.AIR;
		n = 1;
		for (int y = top; y >= floor; y--) {
			at.setY(y);
			int k = kind(chunk.getBlockState(at));
			if (k == kind[n - 1]) {
				bottom[n - 1] = y;
				continue;
			}
			if (n == bottom.length) break;
			bottom[n] = y;
			tops[n] = y;
			kind[n] = k;
			n++;
		}
		read++;
		return DhGroundSurfaceRule.surface(bottom, tops, kind, n);
	}

	/** A block's kind for the surface rule: plants and other blocks one walks through are air. */
	static int kind(BlockState s) {
		if (s.isAir()) return DhGroundSurfaceRule.AIR;
		if (!s.getFluidState().isEmpty()) return DhGroundSurfaceRule.LIQUID;
		if (s.is(BlockTags.LEAVES)) return DhGroundSurfaceRule.LEAVES;
		if (s.is(BlockTags.LOGS)) return DhGroundSurfaceRule.LOG;
		if (s.is(Blocks.SNOW)) return DhGroundSurfaceRule.SNOW;
		if (!s.blocksMotion()) return DhGroundSurfaceRule.AIR;
		return DhGroundSurfaceRule.SOLID;
	}

	/**
	 * Server tick, within DhGroundTruth's budget: the sample columns of tile `key` (tiers 0 to 2: its corners and cells' middles)
	 * read where loaded and not read for REREAD_TICKS; those that changed added to `changedOut`. False: the budget is spent.
	 */
	static boolean readTile(ServerLevel level, Store store, long key, long tick, LinkedHashSet<Long> changedOut) {
		int t = DhGroundTile.keyTier(key);
		if (t > 2) return true;
		int size = DhGroundTile.size(t), cell = DhGroundTile.cell(t), tx = DhGroundTile.keyX(key), tz = DhGroundTile.keyZ(key), n = DhGroundTile.N;
		if (level.getChunkSource().getChunkNow((tx * size + size / 2) >> 4, (tz * size + size / 2) >> 4) == null) return true;
		for (int pass = 0; pass < 2; pass++) {
			int off = pass == 0 ? 0 : cell / 2, last = pass == 0 ? n : n - 1;
			for (int i = 0; i <= last; i++) for (int j = 0; j <= last; j++) {
				if (!DhGroundTruth.budget()) return false;
				int x = tx * size + i * cell + off, z = tz * size + j * cell + off;
				long k = key(x, z);
				Kept was = store.columns.get(k);
				if (was != null && tick - was.at() < REREAD_TICKS) continue;
				long t0 = System.nanoTime();
				int[] c = read(level, x, z);
				DhGroundTruth.spentTick += System.nanoTime() - t0;
				DhGroundTruth.samplesTick++;
				if (c == null) continue;
				store.columns.put(k, new Kept(c[0], c[1], c[2], tick));
				if (was == null || was.ground() != c[0] || was.water() != c[1]) {
					changed++;
					changedOut.add(k);
				}
			}
		}
		return true;
	}

	/** Tile t with the kept columns at its samples laid in (as L0), or t as it is where there are none. */
	static DhGroundTile overlay(Store store, DhGroundTile t) {
		if (store.columns.isEmpty() || t.tier > 2) return t;
		List<DhGroundTruthApply.Column> cols = new ArrayList<>();
		int size = t.size(), cell = t.cell(), n = DhGroundTile.N;
		for (int i = -1; i <= n + 1; i++) for (int j = -1; j <= n + 1; j++) add(store, cols, t.tx * size + i * cell, t.tz * size + j * cell);
		for (int i = -1; i <= n; i++) for (int j = -1; j <= n; j++) add(store, cols, DhGroundTile.middle(t.tier, t.tx, i), DhGroundTile.middle(t.tier, t.tz, j));
		if (cols.isEmpty()) return t;
		DhGroundTile out = DhGroundTruthApply.apply(cols, k -> k == t.key() ? t : null, t.tier).get(t.key());
		return out == null ? t : out;
	}

	private static void add(Store store, List<DhGroundTruthApply.Column> cols, int x, int z) {
		Kept c = store.get(x, z);
		if (c != null && c.ground() != DhGroundSurfaceRule.NO_WATER) cols.add(new DhGroundTruthApply.Column(x, z, c.ground(), c.water(), DhGroundTruthApply.L0));
	}

	/** Every 10 s or so: over KEPT, the columns farthest from every player let go (a batch). */
	static void trim(Store store, double[] xs, double[] zs) {
		int over = store.columns.size() - KEPT * 7 / 8;
		if (store.columns.size() <= KEPT || over <= 0) return;
		List<long[]> far = new ArrayList<>(store.columns.size());
		for (long k : store.columns.keySet()) {
			int x = (int) (k >> 32), z = (int) k;
			double d = Double.MAX_VALUE;
			for (int p = 0; p < xs.length; p++) d = Math.min(d, Math.max(Math.abs(x - xs[p]), Math.abs(z - zs[p])));
			far.add(new long[] {Double.doubleToLongBits(d), k});
		}
		far.sort((a, b) -> Double.compare(Double.longBitsToDouble(b[0]), Double.longBitsToDouble(a[0])));
		for (int i = 0; i < Math.min(over, far.size()); i++) store.columns.remove(far.get(i)[1]);
	}
}
