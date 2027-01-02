package com.yourname.radaraddon.turret;

import java.lang.ref.WeakReference;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;

public final class RingMountedCannon {
	public final BlockPos relAnchor;
	@Nullable
	public UUID entityId;
	int builtRate;
	int builtRateRaw;
	public boolean isLance;
	public boolean isAutocannon;
	boolean lanceHeld;
	long triggerUntil = Long.MIN_VALUE;
	public WeakReference<rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity> entity = new WeakReference<>(null);

	RingMountedCannon(BlockPos relAnchor, @Nullable UUID entityId, int builtRate, int builtRateRaw, boolean isLance, boolean isAutocannon) {
		this.relAnchor = relAnchor.immutable();
		this.entityId = entityId;
		this.builtRate = builtRate;
		this.builtRateRaw = builtRateRaw;
		this.isLance = isLance;
		this.isAutocannon = isAutocannon;
	}

	@Nullable
	public rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity entity() {
		var g = entity.get();
		return g != null && g.isAlive() ? g : null;
	}
}
