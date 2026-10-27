package com.yourname.radaraddon.ai.ship;

import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** A target of the ship AI (SH-1): a player's VS hull ({@code shipId}) or a player on foot ({@code player}); world position, velocity (m/s), range. Top-level data class. */
public final class ShipTarget {
	public final long shipId;
	public final UUID player;
	public final Vec3 pos, vel;
	public final double dist;

	public ShipTarget(long shipId, UUID player, Vec3 pos, Vec3 vel, double dist) {
		this.shipId = shipId;
		this.player = player;
		this.pos = pos;
		this.vel = vel;
		this.dist = dist;
	}

	public String label() {
		return shipId > 0 ? "船" + shipId : "玩家";
	}
}
