package com.yourname.radaraddon.dhground;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.LongPredicate;

/**
 * FAR-MESH: which tiles are drawn (DhGroundMesh). No game types (tools/ai/test_dh_ground.py runs it as it is).
 * <p>
 * Invariant (user/Fable 11-23: "never the fog disk showing"): a tile drawn leaves only once what replaces it (the four below it
 * when it is split, the one above it when they merge) is drawn and up on the GPU (`live`); until then both are drawn. So:
 * <ul>
 * <li>a wanted tile there is drawn;</li>
 * <li>a split tile (above wanted ones) is drawn while not all of its place is there in finer tiles, if it is still had;</li>
 * <li>a wanted tile not there yet: what is had below it is drawn (the finer tiles it replaces, kept);</li>
 * <li>a tile drawn before and not now (leaving) stays drawn until its whole place is drawn and live in others (past the
 * outermost ring it goes: its place is not wanted).</li>
 * </ul>
 */
public final class DhGroundCover {
	private DhGroundCover() {
	}

	/**
	 * The tiles to draw now. `wanted`: the rings' tiles; `split`: the tiles above them; `have`: tiles had (kept ones too);
	 * `before`: drawn so far; `live`: in a tier's buffer on the GPU now; `top`: the coarsest tier.
	 */
	public static Set<Long> drawn(Set<Long> wanted, Set<Long> split, LongPredicate have, Set<Long> before, LongPredicate live, int top) {
		Set<Long> d = new HashSet<>();
		Map<Long, Boolean> memo = new HashMap<>();
		for (long k : wanted) if (DhGroundTile.keyTier(k) == top) cover(k, wanted, split, have, d, memo);
		for (long k : split) if (DhGroundTile.keyTier(k) == top) cover(k, wanted, split, have, d, memo);
		// leaving: kept until their place is drawn and live in others
		Set<Long> above = new HashSet<>();
		for (long k : d) for (long p = DhGroundTile.parent(k); p != DhGroundTile.NONE_KEY && above.add(p); p = DhGroundTile.parent(p)) {
		}
		Set<Long> stay = new HashSet<>();
		for (long k : before) if (!d.contains(k) && have.test(k) && inside(k, wanted, split) && !replaced(k, d, above, live)) stay.add(k);
		d.addAll(stay);
		return d;
	}

	/** Is tile k's place still wanted at all (above wanted tiles, or one of them, or below one)? Past the outermost ring it simply goes. */
	public static boolean inside(long k, Set<Long> wanted, Set<Long> split) {
		if (split.contains(k)) return true;
		for (long p = k; p != DhGroundTile.NONE_KEY; p = DhGroundTile.parent(p)) if (wanted.contains(p)) return true;
		return false;
	}

	/** Is all of tile k's place drawn and live in tiles of `d`: one above it, or all below it (each so)? */
	public static boolean replaced(long k, Set<Long> d, Set<Long> above, LongPredicate live) {
		for (long p = DhGroundTile.parent(k); p != DhGroundTile.NONE_KEY; p = DhGroundTile.parent(p)) if (d.contains(p) && live.test(p)) return true;
		return below(k, d, above, live);
	}

	private static boolean below(long k, Set<Long> d, Set<Long> above, LongPredicate live) {
		if (DhGroundTile.keyTier(k) == 0 || !above.contains(k)) return false;
		for (int c = 0; c < 4; c++) {
			long ch = DhGroundTile.child(k, c);
			if (!(d.contains(ch) && live.test(ch)) && !below(ch, d, above, live)) return false;
		}
		return true;
	}

	/** Is all of tile k's place there: it (wanted), or all below it, or (split) itself had, or (wanted, not had) all below it had? */
	private static boolean whole(long k, Set<Long> wanted, Set<Long> split, LongPredicate have, Map<Long, Boolean> memo) {
		Boolean was = memo.get(k);
		if (was != null) return was;
		boolean w;
		if (wanted.contains(k)) w = have.test(k) || hadBelow(k, have, 0);
		else if (!split.contains(k)) w = false;
		else {
			w = true;
			for (int c = 0; c < 4 && w; c++) w = whole(DhGroundTile.child(k, c), wanted, split, have, memo);
			if (!w) w = have.test(k);
		}
		memo.put(k, w);
		return w;
	}

	/** Is all of k's place had in tiles below it (kept from before a merge)? Two tiers down at most. */
	private static boolean hadBelow(long k, LongPredicate have, int depth) {
		if (DhGroundTile.keyTier(k) == 0 || depth >= 2) return false;
		for (int c = 0; c < 4; c++) {
			long ch = DhGroundTile.child(k, c);
			if (!have.test(ch) && !hadBelow(ch, have, depth + 1)) return false;
		}
		return true;
	}

	private static void cover(long k, Set<Long> wanted, Set<Long> split, LongPredicate have, Set<Long> d, Map<Long, Boolean> memo) {
		if (wanted.contains(k)) {
			if (have.test(k)) d.add(k);
			else addBelow(k, have, d, 0);
			return;
		}
		if (!split.contains(k)) return;
		boolean all = true;
		for (int c = 0; c < 4 && all; c++) all = whole(DhGroundTile.child(k, c), wanted, split, have, memo);
		if (!all && have.test(k)) {
			d.add(k);
			return;
		}
		for (int c = 0; c < 4; c++) cover(DhGroundTile.child(k, c), wanted, split, have, d, memo);
	}

	/** A wanted tile not there yet: the tiles had below it (two tiers down at most). */
	private static void addBelow(long k, LongPredicate have, Set<Long> d, int depth) {
		if (DhGroundTile.keyTier(k) == 0 || depth >= 2) return;
		for (int c = 0; c < 4; c++) {
			long ch = DhGroundTile.child(k, c);
			if (have.test(ch)) d.add(ch);
			else addBelow(ch, have, d, depth + 1);
		}
	}
}
