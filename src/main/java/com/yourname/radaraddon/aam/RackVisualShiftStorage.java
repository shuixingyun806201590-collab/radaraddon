package com.yourname.radaraddon.aam;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 挂架换块（火箭巢计数等）后仍记住视觉平移。独立顶层类。 */
public final class RackVisualShiftStorage extends SavedData {

	public static final String KEY = "radaraddon_rack_visual_shift";

	private final Map<Long, Integer> map = new ConcurrentHashMap<>();

	public RackVisualShiftStorage() {}

	public static RackVisualShiftStorage get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(RackVisualShiftStorage::load, RackVisualShiftStorage::new, KEY);
	}

	public int get(BlockPos pos) {
		if (pos == null) {
			return 0;
		}
		Integer v = map.get(pos.asLong());
		return v == null ? 0 : v;
	}

	public void put(BlockPos pos, int packed) {
		if (pos == null) {
			return;
		}
		if (packed == 0) {
			map.remove(pos.asLong());
		} else {
			map.put(pos.asLong(), packed);
		}
		setDirty();
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		ListTag list = new ListTag();
		for (Map.Entry<Long, Integer> e : map.entrySet()) {
			if (e.getValue() == null || e.getValue() == 0) {
				continue;
			}
			CompoundTag row = new CompoundTag();
			row.putLong("P", e.getKey());
			row.putInt("V", e.getValue());
			list.add(row);
		}
		tag.put("S", list);
		return tag;
	}

	public static RackVisualShiftStorage load(CompoundTag tag) {
		RackVisualShiftStorage s = new RackVisualShiftStorage();
		ListTag list = tag.getList("S", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag row = list.getCompound(i);
			int v = row.getInt("V");
			if (v != 0) {
				s.map.put(row.getLong("P"), v);
			}
		}
		return s;
	}
}
