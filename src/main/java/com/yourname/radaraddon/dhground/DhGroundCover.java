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

	/** Tiers whose membership changed between the two immutable coverage snapshots. */
	public static int changedTiers(Set<Long> before, Set<Long> after) {
		int mask = 0;
		for (Long key : before) if (!after.contains(key)) mask |= 1 << DhGroundTile.keyTier(key);
		for (Long key : after) if (!before.contains(key)) mask |= 1 << DhGroundTile.keyTier(key);
		return mask;
	}

	/** Tiers up a stand-in is asked for: one tile for 4 of the wanted ones (twice as coarse, never missing; user 11-23: two tiers up, 4 times as coarse, was too much). */
	public static final int STAND_IN_UP = 1;

	/**
	 * What to ask for next (Fable 11-23: "blurred, never broken"): first, for every wanted tile (nearest first) whose place has
	 * nothing had on it, above it or below it, a stand-in STAND_IN_UP tiers up (no higher than `top`, once; at the top, itself); then the wanted
	 * tiles, nearest first. Asking nearest first alone, the fine tiers took every ask when the client flew faster than the
	 * server answers, and a place came into the near rings with no tile of any tier for it (bench h100 400 m/s:
	 * t0 asked, t1 t2 asked and dropped late, nothing on screen).
	 */
	public static long[] askOrder(long[] order, Set<Long> wanted, Set<Long> split, LongPredicate have, LongPredicate asked, int top, int most) {
		long[] out = new long[most];
		int n = 0;
		Set<Long> chosen = new HashSet<>();
		for (long k : order) {
			if (n >= most) break;
			if (have.test(k) || hadAbove(k, have) || hadBelow(k, have, 0)) continue;
			long s = k;
			for (int up = 0; up < STAND_IN_UP && DhGroundTile.keyTier(s) < top; up++) s = DhGroundTile.parent(s);
			// (the coarsest tier has nothing above it: the tile itself, first)
			if (s != k && !split.contains(s) || have.test(s) || asked.test(s) || !chosen.add(s)) continue;
			out[n++] = s;
		}
		for (long k : order) {
			if (n >= most) break;
			if (have.test(k) || asked.test(k) || chosen.contains(k)) continue;
			out[n++] = k;
		}
		return java.util.Arrays.copyOf(out, n);
	}

	/**
	 * The wanted tiles ordered by the way the camera goes (user 11-23: fast, the far-off precision fell too much): nearest first
	 * to where the camera will be `lead` seconds on at (vx, vz) blocks a second, so what it is coming to is asked for before
	 * what it is leaving behind. Standing still: nearest first to the camera.
	 */
	public static long[] byWay(long[] keys, double x, double z, double vx, double vz, double lead) {
		return byWay(keys, x, z, vx, vz, lead, -1);
	}

	/** Blocks in front of the camera within which the finest tiers' tiles come first (PL-025 §8 ⑤, Fable 11-23). */
	public static final double FRONT = 1800;
	public static final double FLIGHT_SPEED = 32;

	/** Half-angle 30 degrees. Use squared comparisons to avoid a trigonometric call per tile. */
	public static boolean cone(double dx, double dz, double vx, double vz) {
		double dot = dx*vx + dz*vz, r2 = dx*dx + dz*dz, speed2 = vx*vx + vz*vz;
		return dot > 0 && speed2 >= FLIGHT_SPEED*FLIGHT_SPEED && r2 <= FRONT*FRONT
				&& dot*dot >= .75*r2*speed2;
	}

	/**
	 * As above; and the finest tiers (up to `fineTop`) within FRONT blocks of the camera and in front of it (on its way) count
	 * as half as far: what it is about to fly over is asked for before the rest of the near rings (round 7-9: near ground too
	 * coarse at speed).
	 */
	public static long[] byWay(long[] keys, double x, double z, double vx, double vz, double lead, int fineTop) {
		double ax = x + vx * lead, az = z + vz * lead, speed = Math.hypot(vx, vz);
		long[] rank = new long[keys.length];
		for (int i = 0; i < keys.length; i++) {
			int t = DhGroundTile.keyTier(keys[i]);
			double cx = DhGroundTile.centre(t, DhGroundTile.keyX(keys[i])), cz = DhGroundTile.centre(t, DhGroundTile.keyZ(keys[i]));
			double d = Math.max(Math.abs(cx - ax), Math.abs(cz - az));
			if (fineTop >= 0 && speed >= FLIGHT_SPEED) {
				if (cone(cx-x,cz-z,vx,vz)) d *= .30;
				else if ((cx-x)*vx + (cz-z)*vz <= 0) d *= 1.75;
			} else if (t <= fineTop && speed > 1 && Math.max(Math.abs(cx - x), Math.abs(cz - z)) <= 1000
					&& (cx - x) * vx + (cz - z) * vz >= 0) d *= 0.5;
			rank[i] = (long) Math.min(0x7FFFFFFF, d) << 32 | i;
		}
		java.util.Arrays.sort(rank);
		long[] out = new long[keys.length];
		for (int i = 0; i < keys.length; i++) out[i] = keys[(int) (rank[i] & 0xFFFFFFFFL)];
		return out;
	}

	/** Gaps in a coarser ring, restricted to the active tree. Never request a
	 * coarser replacement for a region already covered by a parent or children. */
	public static long[] uncovered(long[] keys, Set<Long> wanted, Set<Long> split, LongPredicate have) {
		long[] missing = new long[keys.length];
		int n = 0;
		Map<Long, Boolean> memo = new HashMap<>();
		for (long k : keys) {
			if (!wanted.contains(k) && !split.contains(k)) continue;
			if (have.test(k) || hadAbove(k, have) || whole(k, wanted, split, have, memo)) continue;
			missing[n++] = k;
		}
		return java.util.Arrays.copyOf(missing, n);
	}

	private static boolean hadAbove(long k, LongPredicate have) {
		for (long p = DhGroundTile.parent(k); p != DhGroundTile.NONE_KEY; p = DhGroundTile.parent(p)) if (have.test(p)) return true;
		return false;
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
