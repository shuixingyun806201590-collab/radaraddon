package com.yourname.radaraddon.industry;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** 记平台是否已补铺，避免每次进维扫 144×144。 */
public final class IndustrySavedData extends SavedData {

	public static final String NAME = "radaraddon_industry";

	public boolean platformReady;
	public int platformStyle;

	public static IndustrySavedData get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(IndustrySavedData::load, IndustrySavedData::new, NAME);
	}

	public static IndustrySavedData load(CompoundTag tag) {
		IndustrySavedData d = new IndustrySavedData();
		d.platformReady = tag.getBoolean("platformReady");
		d.platformStyle = tag.getInt("platformStyle");
		return d;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		tag.putBoolean("platformReady", platformReady);
		tag.putInt("platformStyle", platformStyle);
		return tag;
	}

	public void markPlatformReady(int style) {
		this.platformReady = true;
		this.platformStyle = style;
		setDirty();
	}
}
