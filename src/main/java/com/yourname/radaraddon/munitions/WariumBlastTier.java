package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.sounds.SoundEvent;

/**
 * Warium {@code ExplosionTier} port. Top-level so EventBus / tick classes stay free of inner types.
 * Thresholds match Warium 1.3.1; our HE (12–32) lands in LARGE / HUGE / COLOSSAL.
 */
public enum WariumBlastTier {
	TINY(0.9, 1.15f, 1.2f, 80f, 0.95f, 1.05f, 15f, 1.1f, 1.15f),
	SMALL(5.0, 1.15f, 1.2f, 80f, 1.0f, 1.05f, 15f, 1.0f, 1.05f),
	MEDIUM(10.0, 1.15f, 1.2f, 80f, 1.15f, 1.2f, 20f, 1.15f, 1.2f),
	LARGE(20.0, 1.15f, 1.2f, 80f, 1.15f, 1.2f, 20f, 1.15f, 1.2f),
	HUGE(30.0, 1.15f, 1.2f, 80f, 1.15f, 1.2f, 20f, 1.15f, 1.2f),
	COLOSSAL(Double.MAX_VALUE, 0.95f, 1.0f, 400f, 1.15f, 1.2f, 60f, 1.15f, 1.2f);

	public final double maxPower;
	public final float rumbleMin;
	public final float rumbleMax;
	public final float farVol;
	public final float farMinP;
	public final float farMaxP;
	public final float nearVol;
	public final float nearMinP;
	public final float nearMaxP;

	WariumBlastTier(double maxPower, float rumbleMin, float rumbleMax, float farVol, float farMinP, float farMaxP,
					float nearVol, float nearMinP, float nearMaxP) {
		this.maxPower = maxPower;
		this.rumbleMin = rumbleMin;
		this.rumbleMax = rumbleMax;
		this.farVol = farVol;
		this.farMinP = farMinP;
		this.farMaxP = farMaxP;
		this.nearVol = nearVol;
		this.nearMinP = nearMinP;
		this.nearMaxP = nearMaxP;
	}

	public static WariumBlastTier of(double power) {
		for (WariumBlastTier t : values()) {
			if (power <= t.maxPower) return t;
		}
		return COLOSSAL;
	}

	public SoundEvent farSound() {
		if (this == TINY) return ModSounds.WARIUM_TINYBLAST.get();
		if (this == SMALL) return ModSounds.WARIUM_SMALLEXPLOSIONDISTANT.get();
		if (this == COLOSSAL) return ModSounds.WARIUM_COLOSSALEXPLOSIONFAR.get();
		return ModSounds.WARIUM_EXPLOSIONLARGEFAR.get();
	}

	public SoundEvent nearSound() {
		if (this == TINY || this == SMALL) return ModSounds.WARIUM_EXPLOSIONSMALL.get();
		if (this == COLOSSAL) return ModSounds.WARIUM_COLOSSALEXPLOSION.get();
		return ModSounds.WARIUM_EXPLOSIONLARGE.get();
	}
}
