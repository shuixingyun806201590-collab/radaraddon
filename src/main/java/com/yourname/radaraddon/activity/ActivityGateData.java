package com.yourname.radaraddon.activity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 主世界一份：活动维总闸。缺 NBT=开，避免已有测试档突然进不去。
 * 顶层类，禁止内部 record。
 */
public final class ActivityGateData extends SavedData {

	public static final String NAME = "radaraddon_activity_gate";

	public boolean enabled = true;

	public static ActivityGateData get(MinecraftServer server) {
		ServerLevel overworld = server.overworld();
		return overworld.getDataStorage().computeIfAbsent(ActivityGateData::load, ActivityGateData::new, NAME);
	}

	public static ActivityGateData load(CompoundTag tag) {
		ActivityGateData d = new ActivityGateData();
		d.enabled = !tag.contains("EN") || tag.getBoolean("EN");
		return d;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		tag.putBoolean("EN", enabled);
		return tag;
	}

	public void setEnabled(boolean on) {
		if (this.enabled == on) return;
		this.enabled = on;
		setDirty();
	}
}
