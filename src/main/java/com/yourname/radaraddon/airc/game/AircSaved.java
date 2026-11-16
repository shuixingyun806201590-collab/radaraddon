package com.yourname.radaraddon.airc.game;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * AIRC-3: the water (and the gas over it) inside the ships of one server, kept with the overworld
 * (data/radaraddon_airc.dat), so a flooded ship is still flooded after a restart. One file for all dimensions, by the ship's
 * id: a ship that goes to another dimension is the same ship there. A new file of its own; nothing existing is changed.
 */
public final class AircSaved extends SavedData {
	private static final String NAME = "radaraddon_airc";
	private static final int VERSION = 2;
	private final Long2ObjectOpenHashMap<AircSavedShip> ships = new Long2ObjectOpenHashMap<>();

	public static AircSaved of(ServerLevel level) {
		return level.getServer().overworld().getDataStorage().computeIfAbsent(AircSaved::load, AircSaved::new, NAME);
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
		// (a file of a later version than this one is read as far as it is understood)
		ListTag list = tag.getList("Ships", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag t = list.getCompound(i);
			int[] cells = t.getIntArray("Cells");
			long[] bits = t.getLongArray("Water"), gas = t.getLongArray("Air");
			if (bits.length == 0 || cells.length != 3 * bits.length) continue;
			double[] water = new double[bits.length], air = gas.length == bits.length ? new double[bits.length] : null;
			for (int k = 0; k < bits.length; k++) {
				water[k] = Double.longBitsToDouble(bits[k]);
				if (air != null) air[k] = Double.longBitsToDouble(gas[k]);
			}
			out.ships.put(t.getLong("Id"), new AircSavedShip(cells, water, air));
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
			long[] bits = new long[s.water.length];
			for (int k = 0; k < bits.length; k++) bits[k] = Double.doubleToLongBits(s.water[k]);
			t.putLongArray("Water", bits);
			if (s.air != null) {
				long[] gas = new long[s.air.length];
				for (int k = 0; k < gas.length; k++) gas[k] = Double.doubleToLongBits(s.air[k]);
				t.putLongArray("Air", gas);
			}
			list.add(t);
		}
		tag.putInt("Version", VERSION);
		tag.put("Ships", list);
		return tag;
	}
}
