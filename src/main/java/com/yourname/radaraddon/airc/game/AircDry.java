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
	private static final java.util.concurrent.atomic.AtomicInteger FAILURES = new java.util.concurrent.atomic.AtomicInteger();
	private static volatile int hooks;

	private AircDry() {
	}

	/**
	 * A hook into the game has run (1 the body's water, 2 the eyes', 4 the camera's, 8 block changes). They are put in without
	 * being required, so that a game version that lacks one starts all the same; this tells which are really there
	 * (/radar_airc shows it).
	 */
	public static void hookSeen(int which) {
		if ((hooks & which) == 0) hooks |= which;
	}

	public static String hooksSeen() {
		int h = hooks;
		return "hooks run so far: body " + ((h & 1) != 0 ? "yes" : "no") + ", eyes " + ((h & 2) != 0 ? "yes" : "no") + ", block changes " + ((h & 8) != 0 ? "yes" : "no") + ", camera " + ((h & 4) != 0 ? "yes" : "no (client only)");
	}

	/** A hook failed: swallowed (the game goes on as it would without the chambers), but said aloud the first few times. */
	public static void hookFailed(String where, Throwable t) {
		if (FAILURES.getAndIncrement() < 5) com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[AIRC] the {} hook failed", where, t);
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

	/**
	 * The same for the camera: with the ship where it is drawn in this frame, not where the last tick left it. A ship under
	 * way is drawn up to a tick ahead of that, and a camera crossing its hull was for a frame on the wrong side of it (the
	 * sea's fog and surface flashing on the way in and out: seen in the user's game).
	 */
	public static double surfaceAtFrame(Level level, double x, double y, double z) {
		if (level == null) return Double.NaN;
		AircWorld w = AircWorld.peek(level);
		if (w == null) return Double.NaN;
		for (AircShipView v : w.views()) {
			if (x < v.minX - 2 || x > v.maxX + 2 || y < v.minY - 2 || y > v.maxY + 2 || z < v.minZ - 2 || z > v.maxZ + 2) continue;
			Object ship = com.yourname.radaraddon.vs2.VsPhysics.loadedShipById(level, v.shipId);
			net.minecraft.world.phys.Vec3 local = ship == null ? null : com.yourname.radaraddon.vs2.VsPhysics.pointToLocal(ship, new net.minecraft.world.phys.Vec3(x, y, z), true);
			int q = local == null ? v.poolAt(x, y, z) : v.poolAtShip(local.x, local.y, local.z);
			if (q >= 0) return v.surfaceY[q];
		}
		return Double.NaN;
	}

	/**
	 * The same for the body of an entity: where the middle of its box is; if that is in no chamber, where its feet are, then
	 * its eyes. (The middle alone was tried: stepping down into a dry cabin, the feet are in the cabin a moment before the
	 * middle is, the game finds the world's water at them, and the entity splashes into water that is not there: seen in the
	 * user's game.)
	 */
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

	/** If the world point is in a chamber: its place in the ship's own blocks into out (x y z), and true. */
	public static boolean shipPoint(Level level, double x, double y, double z, double[] out) {
		if (level == null) return false;
		AircWorld w = AircWorld.peek(level);
		if (w == null) return false;
		for (AircShipView v : w.views()) {
			if (v.poolAt(x, y, z) < 0) continue;
			v.toShip(x, y, z, out);
			return true;
		}
		return false;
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
