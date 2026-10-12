package com.yourname.radaraddon.wingman;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 僚机雷达接触。独立顶层类，禁止塞进 EventBus / Screen / tick 内部。
 */
public final class WingmanContact {

	public final long id;
	public final UUID uuid;
	public final int entityId;
	public final ResourceLocation dim;
	public final Vec3 pos;
	public final Vec3 vel;
	public final double dx;
	public final double dy;
	public final double dz;
	public final long hostShipId;
	public final BlockPos station;

	public WingmanContact(long id, UUID uuid, int entityId, ResourceLocation dim, Vec3 pos, Vec3 vel,
						  double dx, double dy, double dz, long hostShipId, BlockPos station) {
		this.id = id;
		this.uuid = uuid;
		this.entityId = entityId;
		this.dim = dim;
		this.pos = pos == null ? Vec3.ZERO : pos;
		this.vel = vel == null ? Vec3.ZERO : vel;
		this.dx = dx;
		this.dy = dy;
		this.dz = dz;
		this.hostShipId = hostShipId;
		this.station = station == null ? BlockPos.ZERO : station.immutable();
	}

	public AABB box() {
		return AABB.ofSize(pos, Math.max(2.0, dx), Math.max(2.0, dy), Math.max(2.0, dz));
	}
}
