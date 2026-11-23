package com.yourname.radaraddon.dhground;

/**
 * DH-B2-P1/P2 (user client spark 11-23: Distant Horizons drawing our groups of boxes, one draw and its binds a group a frame,
 * about 430 groups, was a good part of the frame; adding one uploads it whole): tiles are drawn in groups of one CELL-block square
 * each (twice that for the coarse tier), tiers 0 and 1 together (64 groups at the most for the default lanes). What to do with one such group now. No game types
 * (tools/ai/test_dh_ground.py runs it as it is).
 * <p>
 * A group is handed to Distant Horizons once and not changed after: when what is in it changes, it is made anew whole and the old
 * one taken away. It is made when none of the tiles wanted in it is still on its way, or HOLD after it first changed (an edge
 * that will not fill does not stay bare). One that gets smaller is made at once. One that has chunks loaded under at least
 * LOADED of it is taken away and not made again for AWAY (the edge of what is loaded otherwise goes back and forth). While
 * frames are low nothing new is made, only taken away or made smaller. Distant Horizons is given OPS groups a tick at the most
 * (a group made anew in place of another counts two), taking away first.
 */
public final class DhGroundGroupRule {
	public static final int CELL = 1024, OPS = 4;
	public static final long HOLD = 1_000_000_000L, AWAY = 60_000_000_000L;
	public static final double LOADED = 0.5;
	/** What to do. */
	public static final int NOTHING = 0, MAKE = 1, TAKE_AWAY = 2;

	private DhGroundGroupRule() {
	}

	/**
	 * The group a tile is drawn in: a key of {@link DhGroundTile}'s kind whose "tier" says the size, 0 for CELL squares (tiers 0
	 * and 1), 1 for squares twice that (the coarse tier: its lane is most of the land, and 1024-block groups there came to 72).
	 */
	public static long cell(long tile) {
		int t = DhGroundTile.keyTier(tile), size = DhGroundTile.size(t), big = t >= 2 ? 1 : 0, side = CELL << big;
		return DhGroundTile.key(big, Math.floorDiv(DhGroundTile.keyX(tile) * size, side), Math.floorDiv(DhGroundTile.keyZ(tile) * size, side));
	}

	/** Blocks a side of a group's square. */
	public static int side(long cell) {
		return CELL << DhGroundTile.keyTier(cell);
	}

	/**
	 * @param drawn       a group of it is drawn now
	 * @param building    one is being made this moment
	 * @param dirty       what is in it changed since the group drawn was made
	 * @param shrinks     it would have fewer boxes than the one drawn
	 * @param pending     tiles wanted in it still on their way (asked, being made)
	 * @param dirtySince  ns: when it first changed since the last group was made
	 * @param loaded      the part of it that has chunks loaded on the client (0 to 1)
	 * @param awayUntil   ns: taken away for being loaded until then
	 */
	public static int decide(long now, boolean drawn, boolean building, boolean dirty, boolean shrinks, int pending, long dirtySince, double loaded, long awayUntil, boolean lowFps) {
		if (building) return NOTHING;
		if (loaded >= LOADED || now < awayUntil) return drawn ? TAKE_AWAY : NOTHING;
		if (!dirty) return NOTHING;
		if (shrinks) return MAKE;
		if (lowFps) return NOTHING;
		if (pending > 0 && now - dirtySince < HOLD) return NOTHING;
		return MAKE;
	}

	/** Operations a decision costs: taking away one; making one with one drawn before it, two (it is taken away after). */
	public static int ops(int what, boolean drawn) {
		return what == NOTHING ? 0 : what == TAKE_AWAY ? 1 : drawn ? 2 : 1;
	}
}
