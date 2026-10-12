package com.yourname.radaraddon.munitions;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 毒气云状态。必须独立顶层类：挂在 {@link GasCloudTracker} 上的内部类会在
 * Forge {@code ModuleClassLoader} 下变成 {@code ClassNotFoundException}
 *（{@code GasCloudTracker$Cloud}），弹道弹毒气弹头引爆直接打崩服务端 tick。
 */
public final class GasCloudSnap {
	public final ResourceKey<Level> dim;
	public final Vec3 center;
	public final double radius;
	public int ticksLeft;

	public GasCloudSnap(ResourceKey<Level> dim, Vec3 center, double radius, int ticks) {
		this.dim = dim;
		this.center = center;
		this.radius = radius;
		this.ticksLeft = ticks;
	}
}
