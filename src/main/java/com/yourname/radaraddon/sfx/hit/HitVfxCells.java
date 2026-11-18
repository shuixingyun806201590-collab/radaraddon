package com.yourname.radaraddon.sfx.hit;

/**
 * VFX-HIT-2: what {@link HitVfxMath#exitDistance} reads at a block cell of the hit's frame (shipyard on a ship).
 * Top-level, pure Java; the server adapter reads loaded chunks only.
 */
public interface HitVfxCells {
	int UNLOADED = -1, OPEN = 0, SOLID = 1;

	/** {@link #SOLID}, {@link #OPEN}, or {@link #UNLOADED} (the walk stops there). */
	int at(int x, int y, int z);
}
