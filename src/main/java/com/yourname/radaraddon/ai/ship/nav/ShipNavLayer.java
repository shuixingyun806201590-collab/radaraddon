package com.yourname.radaraddon.ai.ship.nav;

/**
 * The navigability view of a {@link ShipNavMap} for one draft: a cell is navigable when its floor is known and
 * {@code seaLevel - floorY >= draft + depthMargin} (the depth margin, 1 m by default, covers the integer floor height and the hull
 * settling in a turn). Several hulls with different drafts share one map's samples through their own layers; the clearance fields are
 * cached per layer in the blocks. Obtain one with {@link ShipNavMap#layer(double)}.
 */
public final class ShipNavLayer {
	public final ShipNavMap map;
	public final int index;
	public final double draft;
	public double depthMargin = 1.0;

	ShipNavLayer(ShipNavMap map, int index, double draft) {
		this.map = map;
		this.index = index;
		this.draft = draft;
	}

	boolean navigable(float floor) {
		return !Float.isNaN(floor) && map.seaLevel - floor >= draft + depthMargin;
	}

	/**
	 * Distance (m) from the centre of cell (cx, cz) to the nearest sample that is not navigable (land, shallow, unknown), capped at
	 * {@link ShipNavMap#capMetres()}; -1 while the surroundings up to {@code reachCells} cells away are not sampled yet (the map queues
	 * them: ask again next tick).
	 */
	public double clearance(int cx, int cz, int reachCells) {
		return map.clearance(this, cx, cz, reachCells);
	}

	/**
	 * Conservative clearance of a world point: the containing cell's clearance minus the map's point margin (the point may sit off the
	 * cell centre and the true shore lies somewhere short of the first blocked sample). -1 while pending.
	 */
	public double clearAt(double x, double z, int reachCells) {
		double c = map.clearance(this, map.cellOf(x), map.cellOf(z), reachCells);
		return c < 0.0 ? c : c - map.pointMargin;
	}

	/** Whether the cell's own sample is navigable (false when unknown or not sampled). */
	public boolean navigable(int cx, int cz) {
		return navigable(map.floor(cx, cz));
	}
}
