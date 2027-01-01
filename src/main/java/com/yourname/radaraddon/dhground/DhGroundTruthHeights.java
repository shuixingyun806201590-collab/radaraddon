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

	/** A column had from disk: read again as soon as its chunk is loaded. */
	static final long FROM_DISK = Long.MIN_VALUE / 4;
	/** Columns read and not yet handed to the disk (its region still loading) at the most. */
	static final int UNSAVED_MOST = 65_536;

	/** The world's columns by place (x << 32 | z), and on disk (null: none) behind them. */
	static final class Store {
		final Map<Long, Kept> columns = new HashMap<>();
		volatile DhGroundTruthDisk disk;
		/** Read, changed, not yet taken by the disk (its region was loading). */
		final LinkedHashSet<Long> unsaved = new LinkedHashSet<>();

		/** Column (x, z) as kept: in memory, else on disk (then kept in memory too, to be read again when loaded), else null. */
		Kept get(int x, int z) {
			long k = key(x, z);
			Kept c = columns.get(k);
			if (c != null || disk == null) return c;
			int[] d = disk.get(x, z);
			if (d == null) return null;
			c = new Kept(d[0], d[1], d[2], FROM_DISK);
			columns.put(k, c);
			return c;
		}

		/** Column read now: kept in memory and handed to the disk. */
		void put(long k, Kept c) {
			columns.put(k, c);
			if (disk == null) return;
			if (!disk.put((int) (k >> 32), (int) k, c.ground(), c.water(), c.flags())) {
				unsaved.add(k);
				if (unsaved.size() > UNSAVED_MOST) {
					var it = unsaved.iterator();
					it.next();
					it.remove();
				}
			}
		}

		/** Server tick: what the disk could not take before, handed to it again (its regions loaded meanwhile). */
		void flush() {
			if (disk == null || unsaved.isEmpty()) return;
			int tries = 0;
			for (var it = unsaved.iterator(); it.hasNext() && tries < 1024; tries++) {
				long k = it.next();
				Kept c = columns.get(k);
				if (c == null || disk.put((int) (k >> 32), (int) k, c.ground(), c.water(), c.flags())) it.remove();
			}
		}
	}

	static long key(int x, int z) {
		return (long) x << 32 | (z & 0xFFFFFFFFL);
	}

	/** Column (x, z) read now if its chunk is loaded and the budget allows: null else. */
	static int[] read(ServerLevel level, int x, int z) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) return null;
		return read(level, chunk, x, z);
	}

	/** Column (x, z) of `chunk` (that has it) read now. */
	static int[] read(ServerLevel level, LevelChunk chunk, int x, int z) {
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
		return built(s) ? DhGroundSurfaceRule.BUILT : DhGroundSurfaceRule.SOLID;
	}

	/** Artificial members only. Gravel and tuff can also be the natural bed. */
	static boolean built(BlockState s) {
		var b = s.getBlock();
		return b == Blocks.DEEPSLATE_TILES || b == Blocks.WHITE_CONCRETE || b == Blocks.SMOOTH_STONE
				|| b == Blocks.LIGHT_GRAY_CONCRETE || b == Blocks.POLISHED_ANDESITE || b == Blocks.STONE_BRICKS
				|| b == Blocks.DEEPSLATE_BRICKS || b == Blocks.POLISHED_DEEPSLATE || b == Blocks.ANDESITE_WALL
				|| b == Blocks.POLISHED_ANDESITE_STAIRS || b == Blocks.STONE_SLAB;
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
				Kept was = store.get(x, z);
				if (was != null && tick - was.at() < REREAD_TICKS) continue;
				long t0 = System.nanoTime();
				int[] c = read(level, x, z);
				DhGroundTruth.spentTick += System.nanoTime() - t0;
				DhGroundTruth.samplesTick++;
				if (c == null) continue;
				Kept now = new Kept(c[0], c[1], c[2], tick);
				if (was == null || was.ground() != c[0] || was.water() != c[1]) {
					changed++;
					changedOut.add(k);
					store.put(k, now);
				} else store.columns.put(k, now);
			}
		}
		return true;
	}

	/** Tile t with the kept columns at its samples laid in (as L0), or t as it is where there are none. */
	static DhGroundTile overlay(Store store, DhGroundTile t) {
		if (store.columns.isEmpty() && store.disk == null || t.tier > 2) return t;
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

	/**
	 * A chunk being unloaded (server thread): its sample columns kept read once more before it goes, within DhGroundTruth's
	 * budget (over it: they keep what was read at most REREAD_TICKS ago), so what was built or dug there lately is on disk.
	 */
	static void readChunk(ServerLevel level, Store store, LevelChunk chunk, long tick) {
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
		for (int off = 0; off < DhGroundTruthDisk.LATTICE; off += DhGroundTruthDisk.LATTICE / 2)
			for (int x = x0 + off; x < x0 + 16; x += DhGroundTruthDisk.LATTICE) for (int z = z0 + off; z < z0 + 16; z += DhGroundTruthDisk.LATTICE) {
				long k = key(x, z);
				Kept was = store.columns.get(k);
				if (was == null || was.at() == FROM_DISK) continue;
				if (!DhGroundTruth.budget()) return;
				long t0 = System.nanoTime();
				int[] c = read(level, chunk, x, z);
				DhGroundTruth.spentTick += System.nanoTime() - t0;
				DhGroundTruth.samplesTick++;
				unloadRead++;
				Kept now = new Kept(c[0], c[1], c[2], tick);
				if (was.ground() != c[0] || was.water() != c[1]) {
					changed++;
					store.put(k, now);
				} else store.columns.put(k, now);
			}
	}

	static long unloadRead;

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
