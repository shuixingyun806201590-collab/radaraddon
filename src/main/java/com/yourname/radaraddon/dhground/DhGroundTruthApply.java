package com.yourname.radaraddon.dhground;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongFunction;

/**
 * FM2-1b (11-25): true columns (the ground and water of world column (x, z), from the loaded world (L0) or Distant Horizons
 * (L1), DhGroundSurfaceRule) laid into the tiles that have that column as a sample: a cell's corner (its ring too) or a cell's
 * middle, at every tier and in every tile that has it, so tiles that share a sample keep sharing it bit for bit. A sample
 * takes a column from as good a source as its own or better (0 best); tiles are not changed, new ones are made. No game types
 * (tools/ai/test_dh_ground.py runs it as it is); the client and the server both use it.
 */
public final class DhGroundTruthApply {
	private DhGroundTruthApply() {
	}

	/** Sources, best first. */
	public static final byte L0 = 0, L1 = 1, L2 = 2;

	/**
	 * A repeated server tile may carry new colours but older generator heights. Keep existing samples only when their
	 * source is strictly better (L0 before L1 before L2); equal-priority incoming observations are the fresh authority.
	 * Returns incoming itself when nothing needs retaining, so a colour worker can detect a stale result cheaply.
	 */
	public static DhGroundTile retain(DhGroundTile incoming, DhGroundTile existing) {
		if (existing == null || incoming.key() != existing.key() || existing.cornerFrom == null && existing.heightFrom == null) return incoming;
		Work w = null;
		if (incoming.corners != null && existing.corners != null && existing.cornerFrom != null) {
			for (int i = -1; i <= DhGroundTile.N + 1; i++) for (int j = -1; j <= DhGroundTile.N + 1; j++) {
				int k = (i + 1) * DhGroundTile.CORNERS + j + 1;
				if (existing.cornerFrom[k] >= (incoming.cornerFrom == null ? L2 : incoming.cornerFrom[k])) continue;
				if (w == null) w = new Work(incoming);
				w.groundChanged |= w.corners[k] != existing.corners[k];
				w.corners[k] = existing.corners[k];
				w.cornerFrom[k] = existing.cornerFrom[k];
				short water = DhGroundWater.cornerTop(existing, i, j);
				w.waterChanged |= w.cornerWater[k] != water;
				w.cornerWater[k] = water;
			}
		}
		if (existing.heightFrom != null) {
			for (int i = -1; i <= DhGroundTile.N; i++) for (int j = -1; j <= DhGroundTile.N; j++) {
				int k = DhGroundTile.at(i, j);
				if (existing.heightFrom[k] >= (incoming.heightFrom == null ? L2 : incoming.heightFrom[k])) continue;
				if (w == null) w = new Work(incoming);
				w.groundChanged |= w.heights[k] != existing.heights[k];
				w.heights[k] = existing.heights[k];
				w.heightFrom[k] = existing.heightFrom[k];
				short water = DhGroundWater.middleTop(existing, i, j);
				w.waterChanged |= w.heightWater[k] != water;
				w.heightWater[k] = water;
			}
		}
		return w == null ? incoming : w.build();
	}

	/** One column: where, its ground (the top block's y), its water's top (DhGroundSurfaceRule.NO_WATER: none) and its source. */
	public record Column(int x, int z, int ground, int water, byte from) {
	}

	/** The tiles changed by `columns` among those `had` gives (null: not had), tiers 0 to `top`: key to the new tile. */
	public static Map<Long, DhGroundTile> apply(Iterable<Column> columns, LongFunction<DhGroundTile> had, int top) {
		Map<Long, Work> work = new HashMap<>();
		for (Column c : columns) {
			if (c.ground() == DhGroundSurfaceRule.NO_WATER) continue;
			for (int t = 0; t <= Math.min(top, DhGroundTile.TIERS - 1); t++) {
				int cell = DhGroundTile.cell(t), n = DhGroundTile.N;
				// a corner: x and z multiples of the cell; in tile tx it is corner gx - tx n, -1 to n + 1
				if (Math.floorMod(c.x(), cell) == 0 && Math.floorMod(c.z(), cell) == 0) {
					int gx = Math.floorDiv(c.x(), cell), gz = Math.floorDiv(c.z(), cell);
					for (int tx = Math.floorDiv(gx - n - 1 + n - 1, n); tx <= Math.floorDiv(gx + 1, n); tx++) {
						int i = gx - tx * n;
						if (i < -1 || i > n + 1) continue;
						for (int tz = Math.floorDiv(gz - n - 1 + n - 1, n); tz <= Math.floorDiv(gz + 1, n); tz++) {
							int j = gz - tz * n;
							if (j < -1 || j > n + 1) continue;
							Work w = work(work, had, t, tx, tz);
							if (w != null && w.corners != null) w.corner(i, j, c);
						}
					}
				}
				// a cell's middle: x and z half a cell off the multiples; in tile tx it is cell gx - tx n, -1 to n
				int half = cell / 2;
				if (Math.floorMod(c.x() - half, cell) == 0 && Math.floorMod(c.z() - half, cell) == 0) {
					int gx = Math.floorDiv(c.x() - half, cell), gz = Math.floorDiv(c.z() - half, cell);
					for (int tx = Math.floorDiv(gx - n + n - 1, n); tx <= Math.floorDiv(gx + 1, n); tx++) {
						int i = gx - tx * n;
						if (i < -1 || i > n) continue;
						for (int tz = Math.floorDiv(gz - n + n - 1, n); tz <= Math.floorDiv(gz + 1, n); tz++) {
							int j = gz - tz * n;
							if (j < -1 || j > n) continue;
							Work w = work(work, had, t, tx, tz);
							if (w != null) w.middle(i, j, c);
						}
					}
				}
			}
		}
		Map<Long, DhGroundTile> out = new HashMap<>();
		for (Map.Entry<Long, Work> e : work.entrySet()) if (e.getValue().changed) out.put(e.getKey(), e.getValue().build());
		return out;
	}

	private static Work work(Map<Long, Work> work, LongFunction<DhGroundTile> had, int t, int tx, int tz) {
		long key = DhGroundTile.key(t, tx, tz);
		Work w = work.get(key);
		if (w != null) return w;
		DhGroundTile tile = had.apply(key);
		if (tile == null) return null;
		w = new Work(tile);
		work.put(key, w);
		return w;
	}

	/** A tile's samples copied once, changed, made into a new tile. */
	private static final class Work {
		final DhGroundTile tile;
		final short[] heights, corners, cornerWater, heightWater;
		final byte[] heightFrom, cornerFrom;
		boolean changed;
		boolean groundChanged, waterChanged;

		Work(DhGroundTile t) {
			tile = t;
			heights = t.heights.clone();
			heightFrom = t.heightFrom != null ? t.heightFrom.clone() : filled(heights.length);
			corners = t.corners == null ? null : t.corners.clone();
			cornerFrom = corners == null ? null : t.cornerFrom != null ? t.cornerFrom.clone() : filled(corners.length);
			cornerWater = DhGroundWater.corners(t);
			heightWater = DhGroundWater.middles(t);
		}

		static byte[] filled(int n) {
			byte[] b = new byte[n];
			java.util.Arrays.fill(b, L2);
			return b;
		}

		void corner(int i, int j, Column c) {
			int k = (i + 1) * DhGroundTile.CORNERS + j + 1;
			if (c.from() > cornerFrom[k]) return;
			groundChanged |= corners[k] != c.ground();
			corners[k] = (short) c.ground();
			cornerFrom[k] = c.from();
			short water = c.water() == DhGroundSurfaceRule.NO_WATER ? DhGroundTile.NO_WATER : (short) c.water();
			waterChanged |= cornerWater[k] != water;
			cornerWater[k] = water;
			changed = true;
		}

		void middle(int i, int j, Column c) {
			int k = DhGroundTile.at(i, j);
			if (c.from() > heightFrom[k]) return;
			groundChanged |= heights[k] != c.ground();
			heights[k] = (short) c.ground();
			heightFrom[k] = c.from();
			short water = c.water() == DhGroundSurfaceRule.NO_WATER ? DhGroundTile.NO_WATER : (short) c.water();
			waterChanged |= heightWater[k] != water;
			heightWater[k] = water;
			changed = true;
		}

		DhGroundTile build() {
			DhGroundTile changed = tile.withSamples(heights, corners, heightFrom, cornerFrom, cornerWater, heightWater);
			// Fine samples are generator predictions. Once true terrain changes the base lattice (e.g. old islands), those
			// unchecked sub-cell peaks must not stand above the corrected ground. The existing unsplit/neighbour rules apply.
			return (groundChanged || waterChanged) && tile.fine != null ? changed.withFine(null) : changed;
		}
	}
}

