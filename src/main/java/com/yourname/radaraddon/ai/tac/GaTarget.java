package com.yourname.radaraddon.ai.tac;

import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * One ground / sea target of the ground-attack AI: a VS hull (shipId > 0), a player on foot (player != null), or a fixed point (point:
 * a campaign node's centre given by GaDriver.nukeAt, GA-7). Top-level data class.
 */
public final class GaTarget {
	public final long shipId;
	public final UUID player;
	public final Vec3 pos, vel;
	public final double dist;
	public final boolean point;

	GaTarget(long shipId, UUID player, Vec3 pos, Vec3 vel, double dist) {
		this(shipId, player, pos, vel, dist, false);
	}

	private GaTarget(long shipId, UUID player, Vec3 pos, Vec3 vel, double dist, boolean point) {
		this.shipId = shipId;
		this.player = player;
		this.pos = pos;
		this.vel = vel;
		this.dist = dist;
		this.point = point;
	}

	/** A fixed point at {@code at}, {@code dist} m from us. */
	static GaTarget point(Vec3 at, double dist) {
		return new GaTarget(0L, null, at, Vec3.ZERO, dist, true);
	}

	boolean same(GaTarget o) {
		if (o == null) return false;
		if (point || o.point) return point && o.point && pos.distanceToSqr(o.pos) < 1.0e-6;
		return shipId > 0 ? shipId == o.shipId : player != null && player.equals(o.player);
	}

	String label() {
		return point ? "打击点 " + Math.round(pos.x) + " " + Math.round(pos.y) + " " + Math.round(pos.z) : shipId > 0 ? "船" + shipId : "玩家";
	}
}
