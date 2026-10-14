package com.yourname.radaraddon.deadlystrike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Nose-gun cooldown kept with the world, separate from the brain hash. */
public final class DsMountMemory extends SavedData {
	public static final String NAME = "radaraddon_ds_mount_stock";
	private final java.util.Map<Long, int[]> rows = new java.util.HashMap<>();

	public static void ensure(ServerLevel level, long shipId) {
		if (level == null || shipId == 0L || com.yourname.radaraddon.deadlystrike.v2.DsMountStock.read(shipId, "NOSE_GUN") != null) {
			return;
		}
		int[] saved = get(level).rows.get(shipId);
		if (saved != null) {
			com.yourname.radaraddon.deadlystrike.v2.DsMountStock.remember(shipId, "NOSE_GUN", saved[0], saved[1]);
		}
	}

	public static void store(ServerLevel level, long shipId) {
		if (level == null || shipId == 0L) return;
		int[] now = com.yourname.radaraddon.deadlystrike.v2.DsMountStock.read(shipId, "NOSE_GUN");
		if (now == null) return;
		DsMountMemory data = get(level);
		data.rows.put(shipId, now);
		data.setDirty();
	}

	public static DsMountMemory get(ServerLevel level) {
		if (level == null || level.getServer() == null) return new DsMountMemory();
		return level.getServer().overworld().getDataStorage().computeIfAbsent(DsMountMemory::load, DsMountMemory::new, NAME);
	}

	public static DsMountMemory load(CompoundTag tag) {
		DsMountMemory data = new DsMountMemory();
		if (tag == null) return data;
		ListTag list = tag.getList("m", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag row = list.getCompound(i);
			data.rows.put(row.getLong("ship"), new int[] {row.getInt("cool"), row.getInt("ammo")});
		}
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		ListTag list = new ListTag();
		for (var e : rows.entrySet()) {
			CompoundTag row = new CompoundTag();
			row.putLong("ship", e.getKey());
			row.putInt("cool", e.getValue()[0]);
			row.putInt("ammo", e.getValue()[1]);
			list.add(row);
		}
		tag.put("m", list);
		return tag;
	}
}
