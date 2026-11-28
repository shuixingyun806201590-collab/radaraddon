package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;

/**
 * 挂架出膛点与射向。必须独立顶层类：挂在 {@link RackVsLaunch} 上的内部 record
 * 第一次发射会变成 {@code RackVsLaunch$Spawn}，Forge {@code ModuleClassLoader} CNF 崩端。
 */
public record RackLaunchSpawn(double x, double y, double z, double dx, double dy, double dz, Vec3 mount) {
	public RackLaunchSpawn(double x, double y, double z, double dx, double dy, double dz) {
		this(x, y, z, dx, dy, dz, null);
	}

	public Vec3 pos() {
		return new Vec3(x, y, z);
	}

	public Vec3 dir() {
		return new Vec3(dx, dy, dz);
	}
}
