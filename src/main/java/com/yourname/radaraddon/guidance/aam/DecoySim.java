package com.yourname.radaraddon.guidance.aam;

import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 无实体干扰弹状态。必须顶层类：tick 路径禁止内部 record。
 */
public final class DecoySim {

	public final UUID id;
	public Vec3 pos;
	public Vec3 vel;
	public int age;
	public final String type;
	public final long launchShip;
	public boolean alive = true;

	public DecoySim(UUID id, Vec3 pos, Vec3 vel, String type, long launchShip) {
		this.id = id;
		this.pos = pos == null ? Vec3.ZERO : pos;
		this.vel = vel == null ? Vec3.ZERO : vel;
		this.type = type == null || type.isEmpty() ? CountermeasureCloud.TYPE_BOTH : type;
		this.launchShip = launchShip;
	}

	public UUID id() {
		return id;
	}

	public Vec3 pos() {
		return pos;
	}

	public Vec3 vel() {
		return vel;
	}

	public String type() {
		return type;
	}

	public boolean alive() {
		return alive;
	}

	public void kill() {
		alive = false;
	}
}
