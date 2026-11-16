package com.yourname.radaraddon.airc.game;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * AIRC-3: the water inside the ships of one world, kept with the world (data/radaraddon_airc.dat of that dimension), so a
 * flooded ship is still flooded after a restart. A new file of its own; nothing existing is changed.
 */
public final class AircSaved extends SavedData {
	private static final String NAME = "radaraddon_airc";
	private final Long2ObjectOpenHashMap<AircSavedShip> ships = new Long2ObjectOpenHashMap<>();

	public static AircSaved of(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(AircSaved::load, AircSaved::new, NAME);
	}

	public AircSavedShip get(long shipId) {
		return ships.get(shipId);
	}

	public long[] shipIds() {
		return ships.keySet().toLongArray();
	}

	/** Null: the ship holds no water (its entry goes). */
	public void put(long shipId, AircSavedShip ship) {
		if (ship == null || ship.water.length == 0) {
			if (ships.remove(shipId) != null) setDirty();
			return;
		}
		ships.put(shipId, ship);
		setDirty();
	}

	private static AircSaved load(CompoundTag tag) {
		AircSaved out = new AircSaved();
		ListTag list = tag.getList("Ships", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag t = list.getCompound(i);
			int[] cells = t.getIntArray("Cells"), bits = t.getIntArray("Water");
			if (bits.length == 0 || cells.length != 3 * bits.length) continue;
			float[] water = new float[bits.length];
			for (int k = 0; k < bits.length; k++) water[k] = Float.intBitsToFloat(bits[k]);
			out.ships.put(t.getLong("Id"), new AircSavedShip(cells, water));
		}
		return out;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		ListTag list = new ListTag();
		for (var e : ships.long2ObjectEntrySet()) {
			AircSavedShip s = e.getValue();
			CompoundTag t = new CompoundTag();
			t.putLong("Id", e.getLongKey());
			t.putIntArray("Cells", s.cells);
			int[] bits = new int[s.water.length];
			for (int k = 0; k < bits.length; k++) bits[k] = Float.floatToIntBits(s.water[k]);
			t.putIntArray("Water", bits);
			list.add(t);
		}
		tag.put("Ships", list);
		return tag;
	}
}
