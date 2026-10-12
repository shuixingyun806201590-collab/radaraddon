package com.yourname.radaraddon.strike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 主世界一份轰炸机编队。顶层类。
 */
public final class BomberRaidSavedData extends SavedData {

	public static final String NAME = "radaraddon_bomber_raid";

	public long nextSpawnTick;
	public BomberRaidState raid;

	public static BomberRaidSavedData get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(BomberRaidSavedData::load, BomberRaidSavedData::new, NAME);
	}

	public static BomberRaidSavedData load(CompoundTag tag) {
		BomberRaidSavedData d = new BomberRaidSavedData();
		d.nextSpawnTick = tag.getLong("NST");
		if (tag.contains("R")) {
			d.raid = BomberRaidState.load(tag.getCompound("R"));
		}
		return d;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		tag.putLong("NST", nextSpawnTick);
		if (raid != null) {
			tag.put("R", raid.save());
		}
		return tag;
	}
}
