package com.yourname.radaraddon.airc.game;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * AIRC-3: is a place inside a ship's chamber that the sea has no way into? What the entity and camera hooks ask. Safe from any
 * thread; costs a few comparisons when no ship is near.
 */
public final class AircDry {
	private AircDry() {
	}

	public static boolean at(Level level, double x, double y, double z) {
		if (level == null) return false;
		AircWorld w = AircWorld.peek(level);
		if (w == null) return false;
		for (AircShipView v : w.views()) if (v.dry(x, y, z)) return true;
		return false;
	}

	/** The body of an entity: the middle of its box. */
	public static boolean body(Entity e) {
		try {
			return at(e.level(), e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ());
		} catch (RuntimeException ex) {
			return false;
		}
	}

	/** The eyes of an entity. */
	public static boolean eyes(Entity e) {
		try {
			return at(e.level(), e.getX(), e.getEyeY(), e.getZ());
		} catch (RuntimeException ex) {
			return false;
		}
	}
}
