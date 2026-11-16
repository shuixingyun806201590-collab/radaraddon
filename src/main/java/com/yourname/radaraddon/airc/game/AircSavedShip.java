package com.yourname.radaraddon.airc.game;

/**
 * AIRC-3: what a ship held when it was last written down: per pool that is not simply a dry room, one cell of the pool
 * (shipyard block coordinates), the m3 of water in it and its gas (m3 at one atmosphere; null in a file written before gas
 * was kept). A cell, not the pool's number: the pools are cut anew when the ship loads, and the cell still finds its pool.
 */
public final class AircSavedShip {
	public final int[] cells;
	public final double[] water, air;

	public AircSavedShip(int[] cells, double[] water, double[] air) {
		this.cells = cells;
		this.water = water;
		this.air = air;
	}
}
