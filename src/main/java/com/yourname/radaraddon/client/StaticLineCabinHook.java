package com.yourname.radaraddon.client;

import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** One jumper hooked up in the cabin, for StaticLineCabinHooks: his entity id, the cabin block he was shown by, his cable block. Top-level. */
@OnlyIn(Dist.CLIENT)
public final class StaticLineCabinHook {
	final int entity;
	final BlockPos near, cable;
	final long lookedAt;
	long shownAt;

	StaticLineCabinHook(int entity, BlockPos near, BlockPos cable, long lookedAt) {
		this.entity = entity;
		this.near = near;
		this.cable = cable;
		this.lookedAt = lookedAt;
		this.shownAt = lookedAt;
	}
}
