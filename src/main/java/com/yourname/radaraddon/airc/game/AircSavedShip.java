package com.yourname.radaraddon.airc.game;

/**
 * AIRC-3: the water a ship held when it was last written down: per pool with water, one cell of the pool (shipyard block
 * coordinates) and the m3 in it. A cell, not the pool's number: the pools are cut anew when the ship loads, and the cell
 * still finds its pool.
 */
public final class AircSavedShip {
	public final int[] cells;
	public final float[] water;

	public AircSavedShip(int[] cells, float[] water) {
		this.cells = cells;
		this.water = water;
	}
}
