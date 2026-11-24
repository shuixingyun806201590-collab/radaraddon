package com.yourname.radaraddon.tankgun;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * TKG-1 stop-gap for the tank round's reach (integration session 11-24, until TKG-2 brings corridor tickets): CBC
 * queues a force-load of the chunk a cannon projectile is in on every tick ({@code projectilesCanChunkload}, default
 * on, no per-type switch), so a 32 blocks/tick round dragged chunk loading out to x ~ 5800 in the container (card 6.6;
 * PL-032 9.3: second-long stalls before). The round is removed, silently (no explosion, no effect):
 * <ul>
 * <li>before it would fly into a chunk that is not entity-ticking - so CBC only ever queues chunks already loaded;</li>
 * <li>after {@link #MAX_RANGE} blocks from where it started, or {@link #MAX_TICKS} ticks, whichever comes first.</li>
 * </ul>
 * Constants for now (TKG-2 makes them configurable with the corridor tickets). Pure checks, no state. Top-level class.
 */
public final class TankRoundLimits {
	public static final double MAX_RANGE = 1200.0;
	public static final int MAX_TICKS = 60;
	/** Segment sampling step: below a chunk's width, so a 32-block move cannot step over an unloaded chunk. */
	private static final double STEP = 8.0;

	private TankRoundLimits() {}

	/** Why the round must go now, or null to fly on. */
	public static String reason(ServerLevel level, Vec3 launch, Vec3 pos, Vec3 motion, int ticks) {
		if (ticks >= MAX_TICKS) return "lifetime " + ticks + " ticks";
		if (launch != null && launch.distanceTo(pos) >= MAX_RANGE) return "range " + (int) launch.distanceTo(pos) + " blocks";
		double len = motion.length();
		int n = Math.max(1, (int) Math.ceil(len / STEP));
		for (int i = 1; i <= n; i++) {
			Vec3 p = pos.add(motion.scale(i / (double) n));
			if (!level.isPositionEntityTicking(BlockPos.containing(p))) return "unloaded ground ahead at " + BlockPos.containing(p).toShortString();
		}
		return null;
	}
}
