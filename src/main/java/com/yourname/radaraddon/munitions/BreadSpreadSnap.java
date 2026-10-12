package com.yourname.radaraddon.munitions;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * 面包 2.6 凝固汽油 / 毒气向外铺的一圈。独立顶层类，不要写成内部 record。
 */
public final class BreadSpreadSnap {
	public final ResourceKey<Level> dim;
	public final double x;
	public final double y;
	public final double z;
	public final boolean napalm;
	public final int lastStep;
	public int step;
	public int wait;

	public BreadSpreadSnap(ResourceKey<Level> dim, double x, double y, double z, boolean napalm, int lastStep) {
		this.dim = dim;
		this.x = x;
		this.y = y;
		this.z = z;
		this.napalm = napalm;
		this.lastStep = lastStep;
	}
}
