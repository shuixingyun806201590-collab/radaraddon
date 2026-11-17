package com.yourname.radaraddon.parachute;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * PC-6 r3: the server's note of a jumper out of the door with his pack armed by the static line (StaticLineHooks): the
 * level, the height he left at (world y), his height last tick (his fall speed: the server's copy of a player has no
 * real velocity), when the countdown was last shown. Never synced or saved. Top-level class.
 */
public final class StaticLineFall {
	public final ResourceKey<Level> dim;
	public final double exitY;
	public double lastY;
	public long lastShown = Long.MIN_VALUE / 2;
	/** PC-7, an NPC's: not before this game tick is his pack tried again (its seat was refused). */
	public long nextPull = Long.MIN_VALUE / 2;

	public StaticLineFall(ResourceKey<Level> dim, double exitY) {
		this.dim = dim;
		this.exitY = exitY;
		this.lastY = exitY;
	}
}
