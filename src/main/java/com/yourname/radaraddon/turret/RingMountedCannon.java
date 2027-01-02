package com.yourname.radaraddon.turret;

import java.lang.ref.WeakReference;
import net.minecraft.core.BlockPos;

/** A single horizontal attachment with its own rate and trigger. */
final class RingMountedCannon {
	final BlockPos relAnchor;
	int builtRate;
	int builtRateRaw;
	long triggerUntil = Long.MIN_VALUE;
	WeakReference<rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity> entity = new WeakReference<>(null);

	RingMountedCannon(BlockPos relAnchor, int builtRate, int builtRateRaw) {
		this.relAnchor = relAnchor.immutable();
		this.builtRate = builtRate;
		this.builtRateRaw = builtRateRaw;
	}
}
