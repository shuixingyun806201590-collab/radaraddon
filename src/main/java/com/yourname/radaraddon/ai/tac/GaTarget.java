package com.yourname.radaraddon.ai.tac;

import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** One ground / sea target of the ground-attack AI: a VS hull (shipId > 0) or a player on foot (player != null). Top-level data class. */
public final class GaTarget {
	public final long shipId;
	public final UUID player;
	public final Vec3 pos, vel;
	public final double dist;

	GaTarget(long shipId, UUID player, Vec3 pos, Vec3 vel, double dist) {
		this.shipId = shipId;
		this.player = player;
		this.pos = pos;
		this.vel = vel;
		this.dist = dist;
	}

	boolean same(GaTarget o) {
		return o != null && (shipId > 0 ? shipId == o.shipId : player != null && player.equals(o.player));
	}

	String label() {
		return shipId > 0 ? "船" + shipId : "玩家";
	}
}
