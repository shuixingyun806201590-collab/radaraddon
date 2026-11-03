package com.yourname.radaraddon.ai.ground.nav;

/**
 * GV-16: the surface a ground vehicle drives on in one world column, when the heightmap top is a thin thing hanging over it.
 * <p>The world heightmaps ({@code MOTION_BLOCKING(_NO_LEAVES)}) stop at the highest block that blocks motion, and a chain does: in the
 * campaign towns the tram's contact wires (a chain 7 above each track, along the street) and span wires (a chain 8 above the street,
 * right across it every 12 blocks) made every street read as walls 7–8 m high — 11-03 log: every test tank "no path" and two T-72s 38 m
 * apart "看不见" in the town at 801, −872.
 * <p>Rule: the top is a layer of at most {@code thinMax} THIN blocks (thin in height or footprint: chain, bars, lantern, slab — never a
 * fence / wall / full block, which the game side reports as SOLID), under it at least {@code headroom} blocks with no collision, then a
 * floor (anything that is not AIR): the floor is the surface. Otherwise the top stays the surface (a low thin roof stays an obstacle; a
 * bridge deck of full blocks stays the surface, so bridges are not lost).
 * <p>The game side fills the column from the top down into an int array (no lambdas, no Minecraft types here). Top-level class.
 */
public final class GroundColumnFloor {
	/** Column kinds, top down. */
	public static final int AIR = 0, THIN = 1, SOLID = 2, FLUID = 3;
	/** Default thin layer thickness and the blocks the game side reads below the top (thin layer + headroom + floor, with room). */
	public static final int THIN_MAX = 2, SCAN = 16;

	private GroundColumnFloor() {
	}

	/** Blocks below the heightmap top of the surface ({@code 0} = the top is the surface); {@code kinds[0]} is the top block. */
	public static int depth(int[] kinds, int n, int headroom, int thinMax) {
		if (n <= 0 || kinds[0] != THIN) return 0;
		int i = 0;
		while (i < n && kinds[i] == THIN) {
			i++;
			if (i > thinMax) return 0;
		}
		int gap = 0;
		while (i < n && kinds[i] == AIR) {
			gap++;
			i++;
		}
		if (gap < headroom || i >= n) return 0;
		return i;
	}
}
