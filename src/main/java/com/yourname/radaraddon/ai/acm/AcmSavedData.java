package com.yourname.radaraddon.ai.acm;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * NEW per-save setting for the ACM brain ({@code radaraddon_acm_v1}, overworld data storage).
 * Default OFF: with it off FighterAirPilot runs exactly the pre-ACM paths. Never stores per-aircraft state.
 */
public final class AcmSavedData extends SavedData {
	public static final String NAME = "radaraddon_acm_v1";
	public static final String TAG_ENABLED = "Enabled";
	public static final String TAG_AGGRESSION = "Aggression";

	private boolean enabled;
	private double aggression = AcmFireControl.DEFAULT_AGGRESSION;

	public static AcmSavedData get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(AcmSavedData::load, AcmSavedData::new, NAME);
	}

	public boolean enabled() {
		return enabled;
	}

	public double aggression() {
		return aggression;
	}

	public void setEnabled(boolean on) {
		if (enabled != on) {
			enabled = on;
			setDirty();
		}
	}

	public void setAggression(double a) {
		double v = Double.isFinite(a) ? Math.max(0.0, Math.min(1.0, a)) : AcmFireControl.DEFAULT_AGGRESSION;
		if (v != aggression) {
			aggression = v;
			setDirty();
		}
	}

	public static AcmSavedData load(CompoundTag tag) {
		AcmSavedData data = new AcmSavedData();
		data.enabled = tag.getBoolean(TAG_ENABLED);
		if (tag.contains(TAG_AGGRESSION)) {
			double a = tag.getDouble(TAG_AGGRESSION);
			data.aggression = Double.isFinite(a) ? Math.max(0.0, Math.min(1.0, a)) : AcmFireControl.DEFAULT_AGGRESSION;
		}
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		tag.putBoolean(TAG_ENABLED, enabled);
		tag.putDouble(TAG_AGGRESSION, aggression);
		return tag;
	}
}
