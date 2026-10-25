package com.yourname.radaraddon.ai.tac;

import net.minecraft.world.entity.Entity;

/** A JDAM in the air whose GPS point GaPilot still moves with its target until the game tick {@code until} (GA-5). Top-level data class. */
final class JdamTrack {
	final Entity bomb;
	GaTarget target;
	final long until;

	JdamTrack(Entity bomb, GaTarget target, long until) {
		this.bomb = bomb;
		this.target = target;
		this.until = until;
	}
}
