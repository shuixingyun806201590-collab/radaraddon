package com.yourname.radaraddon.harbor;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Horizontal circle (XZ) that skips TAOV AI ship/mob spawns. Independent of TAOV 避风港 SavedData.
 */
public final class AiDenyZoneStorage extends SavedData {

	public static final String KEY = "radaraddon_ai_deny_zones";
	public static final int RADIUS_MIN = 1;
	public static final int RADIUS_MAX = 4096;

	private final Map<Long, Integer> zones = new ConcurrentHashMap<>();

	public AiDenyZoneStorage() {}

	public static AiDenyZoneStorage get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(AiDenyZoneStorage::load, AiDenyZoneStorage::new, KEY);
	}

	public void put(BlockPos pos, int radius) {
		if (pos == null) return;
		int r = Math.max(RADIUS_MIN, Math.min(RADIUS_MAX, radius));
		Integer old = zones.put(pos.asLong(), r);
		if (old == null || old != r) {
			setDirty();
		}
	}

	public void remove(BlockPos pos) {
		if (pos == null) return;
		if (zones.remove(pos.asLong()) != null) {
			setDirty();
		}
	}

	public static boolean isProtected(ServerLevel level, BlockPos pos) {
		if (level == null || pos == null) return false;
		return get(level).contains(pos);
	}

	public boolean contains(BlockPos pos) {
		if (pos == null || zones.isEmpty()) return false;
		int px = pos.getX();
		int pz = pos.getZ();
		Iterator<Map.Entry<Long, Integer>> it = zones.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Long, Integer> e = it.next();
			BlockPos origin = BlockPos.of(e.getKey());
			int r = e.getValue();
			double dx = px - origin.getX();
			double dz = pz - origin.getZ();
			if (dx * dx + dz * dz <= (double) r * (double) r) {
				return true;
			}
		}
		return false;
	}

	public void forEachCenter(BiConsumer<Double, Double> consumer) {
		if (consumer == null || zones.isEmpty()) return;
		for (Long key : zones.keySet()) {
			if (key == null) continue;
			BlockPos origin = BlockPos.of(key);
			consumer.accept(origin.getX() + 0.5, origin.getZ() + 0.5);
		}
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		ListTag list = new ListTag();
		for (Map.Entry<Long, Integer> e : zones.entrySet()) {
			CompoundTag row = new CompoundTag();
			row.putLong("P", e.getKey());
			row.putInt("R", e.getValue());
			list.add(row);
		}
		tag.put("Zones", list);
		return tag;
	}

	private static AiDenyZoneStorage load(CompoundTag tag) {
		AiDenyZoneStorage data = new AiDenyZoneStorage();
		ListTag list = tag.getList("Zones", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag row = list.getCompound(i);
			data.zones.put(row.getLong("P"), Math.max(RADIUS_MIN, Math.min(RADIUS_MAX, row.getInt("R"))));
		}
		return data;
	}
}
