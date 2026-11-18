package com.yourname.radaraddon.vs2;

/**
 * VSPEED-2: one column's standing with the physics. `have`: the lowest section given to VS by us (those from it up to
 * the world's top are held; over the top: none). `wanted`: the last tick a fast ship needed the column. `pending`: its
 * ground is being worked out. `retry`: not asked again before this tick (the generator failed on it).
 */
public final class VsAheadHeld {
	public int have;
	public long wanted, retry;
	public boolean pending;

	public VsAheadHeld(int have, long wanted) {
		this.have = have;
		this.wanted = wanted;
	}
}
