package com.yourname.radaraddon.ai.ground.nav;

/**
 * Column classes a {@link GroundTerrain} reports. Passability and cost per class are decided by {@link GroundNavRules} (the vehicle),
 * not here; the terrain only says what the column is made of.
 */
public final class GroundCell {
	/** Not loaded / not known: never passable, never assumed. */
	public static final int UNKNOWN = 0;
	/** Ordinary ground (grass, dirt, stone, ...). */
	public static final int OPEN = 1;
	/** Road surface (dirt path, gravel, stone bricks, cobblestone, concrete, ...): preferred. */
	public static final int ROAD = 2;
	/** Soft ground (sand, mud, soul sand, deep snow): slower. */
	public static final int SOFT = 3;
	/** Water over the floor; passable only up to the vehicle's ford depth. */
	public static final int WATER = 4;
	/** Tree trunk or canopy column: hard obstacle (the height is the ground under it when known). */
	public static final int TREE = 5;
	/** Hard obstacle: wall, fence, glass, building, any non-full block the tracks cannot rest on, overhang below hull height. */
	public static final int SOLID = 6;
	/** Lava or fire: hard obstacle. */
	public static final int LAVA = 7;
	/**
	 * GV-13: a thin man-made obstacle the tracks crush (TR-6 G: a fence, a garden wall, glass, at most {@code crushRise} blocks over the
	 * ground on both sides and at most three layers thick across): the height is the ground under it, {@link GroundTerrain#waterDepth}
	 * reports the approach speed (m/s) the tracks need to break it; {@link GroundNavRules} decides whether this vehicle may plan through.
	 */
	public static final int CRUSH = 8;
	public static final int COUNT = 9;

	private GroundCell() {
	}

	/** True for classes that are never driven on whatever the vehicle. */
	public static boolean hard(int cls) {
		return cls == UNKNOWN || cls == TREE || cls == SOLID || cls == LAVA;
	}
}
