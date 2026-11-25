package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundSurfaceRule;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundTruthApply;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongConsumer;
import java.util.function.LongFunction;
import java.util.function.LongPredicate;

/**
 * FM2-1b (11-25): the true columns waiting laid into the mesh's tiles, a tier at a time, off the render and client threads
 * (DhGroundMeshTruth's own thread). A tier's batch is all or nothing for a column: if any of that tier's tiles that have the column
 * is busy (on screen and still fading in), the column waits for that tier, so tiles that share a sample keep sharing it bit for bit
 * while they morph. A tier already morphing takes no new batch. No game types (the module bench runs it as it is).
 */
final class DhGroundMeshTruthLay {
	private DhGroundMeshTruthLay() {
	}

	/** The keys of tier t's tiles that have column c as a sample (a corner, its ring too, or a middle): DhGroundTruthApply's own ranges. */
	static void tiles(DhGroundTruthApply.Column c, int t, LongConsumer to) {
		if (c.ground() == DhGroundSurfaceRule.NO_WATER) return;
		int cell = DhGroundTile.cell(t), n = DhGroundTile.N;
		if (Math.floorMod(c.x(), cell) == 0 && Math.floorMod(c.z(), cell) == 0) {
			int gx = Math.floorDiv(c.x(), cell), gz = Math.floorDiv(c.z(), cell);
			for (int tx = Math.floorDiv(gx - n - 1 + n - 1, n); tx <= Math.floorDiv(gx + 1, n); tx++) {
				int i = gx - tx * n;
				if (i < -1 || i > n + 1) continue;
				for (int tz = Math.floorDiv(gz - n - 1 + n - 1, n); tz <= Math.floorDiv(gz + 1, n); tz++) {
					int j = gz - tz * n;
					if (j < -1 || j > n + 1) continue;
					to.accept(DhGroundTile.key(t, tx, tz));
				}
			}
		}
		int half = cell / 2;
		if (Math.floorMod(c.x() - half, cell) == 0 && Math.floorMod(c.z() - half, cell) == 0) {
			int gx = Math.floorDiv(c.x() - half, cell), gz = Math.floorDiv(c.z() - half, cell);
			for (int tx = Math.floorDiv(gx - n + n - 1, n); tx <= Math.floorDiv(gx + 1, n); tx++) {
				int i = gx - tx * n;
				if (i < -1 || i > n) continue;
				for (int tz = Math.floorDiv(gz - n + n - 1, n); tz <= Math.floorDiv(gz + 1, n); tz++) {
					int j = gz - tz * n;
					if (j < -1 || j > n) continue;
					to.accept(DhGroundTile.key(t, tx, tz));
				}
			}
		}
	}

	/**
	 * The waiting columns laid into tiers 0 to `top` (tiers whose `tierBusy` is set skipped): each wait's bit for a tier cleared when
	 * it was laid there or none of that tier's tiles had it, kept when one that has it is `busy`. `had`: the tile now had (null: none).
	 * Tiles whose samples came out the same are left out.
	 */
	static List<DhGroundMeshLaid> lay(List<DhGroundMeshWait> waits, int top, boolean[] tierBusy, LongFunction<DhGroundTile> had, LongPredicate busy) {
		List<DhGroundMeshLaid> out = new ArrayList<>();
		boolean[] st = new boolean[2];
		for (int t = 0; t <= Math.min(top, DhGroundTile.TIERS - 1); t++) {
			if (tierBusy[t]) continue;
			List<DhGroundTruthApply.Column> go = new ArrayList<>();
			for (DhGroundMeshWait w : waits) {
				if ((w.tiers & 1 << t) == 0) continue;
				st[0] = st[1] = false;
				tiles(w.column, t, k -> {
					if (had.apply(k) == null) return;
					st[0] = true;
					if (busy.test(k)) st[1] = true;
				});
				if (st[1]) continue;
				w.tiers &= ~(1 << t);
				if (st[0]) go.add(w.column);
			}
			if (go.isEmpty()) continue;
			int tier = t;
			Map<Long, DhGroundTile> used = new HashMap<>();
			Map<Long, DhGroundTile> made = DhGroundTruthApply.apply(go, k -> {
				if (DhGroundTile.keyTier(k) != tier) return null;
				DhGroundTile x = had.apply(k);
				if (x != null) used.put(k, x);
				return x;
			}, tier);
			List<Long> keys = new ArrayList<>();
			for (Map.Entry<Long, DhGroundTile> e : made.entrySet()) if (!same(used.get(e.getKey()), e.getValue())) keys.add(e.getKey());
			if (keys.isEmpty()) continue;
			keys.sort(null);
			long[] k = new long[keys.size()];
			DhGroundTile[] from = new DhGroundTile[k.length], now = new DhGroundTile[k.length];
			for (int q = 0; q < k.length; q++) {
				k[q] = keys.get(q);
				from[q] = used.get(k[q]);
				now[q] = made.get(k[q]);
			}
			out.add(new DhGroundMeshLaid(t, k, from, now, go));
		}
		return out;
	}

	/** Do two tiles draw the same ground (their samples the same)? */
	static boolean same(DhGroundTile a, DhGroundTile b) {
		return a != null && b != null && Arrays.equals(a.heights, b.heights) && Arrays.equals(a.corners, b.corners)
			&& Arrays.equals(a.heightFrom, b.heightFrom) && Arrays.equals(a.cornerFrom, b.cornerFrom)
			&& Arrays.equals(a.cornerWater, b.cornerWater)
			&& Arrays.equals(a.cornerCanopy, b.cornerCanopy) && Arrays.equals(a.heightCanopy, b.heightCanopy)
			&& Arrays.equals(a.cornerCrownProfile,b.cornerCrownProfile) && Arrays.equals(a.heightCrownProfile,b.heightCrownProfile);
	}
}
