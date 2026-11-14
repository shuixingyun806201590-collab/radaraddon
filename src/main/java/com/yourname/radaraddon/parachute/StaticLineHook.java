package com.yourname.radaraddon.parachute;

import java.util.UUID;

/**
 * PC-6: one jumper hooked onto a static line cable: who, and the cable's run he can slide along - its end blocks
 * {@code lo}..{@code hi} on the cable's axis (block coordinates, the cable's own frame: shipyard on a ship). Kept by
 * StaticLineCableBlockEntity, synced to clients, never saved. Top-level class.
 */
public final class StaticLineHook {
	public final UUID player;
	public final int lo, hi;

	public StaticLineHook(UUID player, int lo, int hi) {
		this.player = player;
		this.lo = Math.min(lo, hi);
		this.hi = Math.max(lo, hi);
	}
}
