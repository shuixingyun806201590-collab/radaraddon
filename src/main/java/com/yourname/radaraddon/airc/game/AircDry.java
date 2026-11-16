package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * AIRC-3: the water of the ships' chambers as the entity and camera hooks ask for it. Inside a chamber the chamber's own
 * water rules, not the world's: a point over its surface is dry though the sea stands there, a point under it is wet though
 * the world has air there. Safe from any thread; costs a few comparisons when no ship is near.
 */
public final class AircDry {
	private AircDry() {
	}

	/**
	 * NaN: the point is in no chamber (the world's water rules). Otherwise the world height of the water surface of the chamber
	 * the point is in (negative infinity: the chamber has no water).
	 */
	public static double surfaceAt(Level level, double x, double y, double z) {
		if (level == null) return Double.NaN;
		AircWorld w = AircWorld.peek(level);
		if (w == null) return Double.NaN;
		for (AircShipView v : w.views()) {
			double s = v.surfaceAt(x, y, z);
			if (!Double.isNaN(s)) return s;
		}
		return Double.NaN;
	}

	/** The same for the body of an entity: the middle of its box, else its feet, else its eyes. */
	public static double bodySurface(Entity e) {
		try {
			Level level = e.level();
			double s = surfaceAt(level, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ());
			if (Double.isNaN(s)) s = surfaceAt(level, e.getX(), e.getY() + 0.1, e.getZ());
			if (Double.isNaN(s)) s = surfaceAt(level, e.getX(), e.getEyeY(), e.getZ());
			return s;
		} catch (RuntimeException ex) {
			return Double.NaN;
		}
	}

	public static double eyeSurface(Entity e) {
		try {
			return surfaceAt(e.level(), e.getX(), e.getEyeY(), e.getZ());
		} catch (RuntimeException ex) {
			return Double.NaN;
		}
	}

	/**
	 * Is there a fluid block of a ship itself at this world point (a tank or a bath built on board)? That water is the ship's
	 * own and stays whatever the chamber says.
	 */
	public static boolean shipFluidAt(Level level, double x, double y, double z) {
		try {
			AircWorld w = AircWorld.peek(level);
			if (w == null) return false;
			double[] p = new double[3];
			for (AircShipView v : w.views()) {
				if (v.poolAt(x, y, z) < 0) continue;
				v.toShip(x, y, z, p);
				BlockState s = LoadedBlocks.state(level, BlockPos.containing(p[0], p[1], p[2]));
				return s != null && !s.getFluidState().isEmpty();
			}
		} catch (RuntimeException ex) {
			// no answer: not the ship's own
		}
		return false;
	}
}
