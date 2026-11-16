package com.yourname.radaraddon.airc;

/**
 * AIRC-2a: what a hull holds, per pool: water (m3; at the pool's volume the pool is full, and the sliver over it is the head
 * of that full pool) and gas (m3 at one atmosphere). Mutable, touched by one thread only; whoever writes into it from outside
 * the solver says so with {@link #touch()}. Top-level.
 */
public final class AircState {
	public final double[] water, air;
	private int version;

	private AircState(int pools) {
		water = new double[pools];
		air = new double[pools];
	}

	/** A hull with no water in it, every pool full of air at one atmosphere. */
	public static AircState dry(AircTopology t) {
		AircState s = new AircState(t.pools());
		System.arraycopy(t.poolVolume, 0, s.air, 0, s.air.length);
		return s;
	}

	/** The water really in a pool: its amount without the sliver that is a full pool's head. */
	public double volume(AircTopology t, int pool) {
		double w = water[pool];
		return w > 0 ? Math.min(w, t.poolVolume[pool]) : 0;
	}

	public double totalWater(AircTopology t) {
		double sum = 0;
		for (int q = 0; q < water.length; q++) sum += volume(t, q);
		return sum;
	}

	/** Put water into a pool by hand; the room left over it holds gas at one atmosphere. */
	public void set(AircTopology t, int pool, double waterVolume) {
		double cap = t.poolVolume[pool], w = Math.min(Math.max(waterVolume, 0), cap);
		water[pool] = w;
		air[pool] = cap - w;
		version++;
	}

	public void touch() {
		version++;
	}

	public int version() {
		return version;
	}
}
