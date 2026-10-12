package com.yourname.radaraddon.deadlystrike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 世界存档里的命名作战程序。 */
public final class DsLibrarySavedData extends SavedData {

	public static final String NAME = "radaraddon_ds_library";
	public static final int MAX = 64;

	public final Map<String, DsLibraryEntry> programs = new LinkedHashMap<>();
	public String airDefault = "";
	public String bomberDefault = "";
	public String surfaceDefault = "";

	public static DsLibrarySavedData get(MinecraftServer server) {
		if (server == null) {
			return new DsLibrarySavedData();
		}
		ServerLevel overworld = server.overworld();
		return overworld.getDataStorage().computeIfAbsent(DsLibrarySavedData::load, DsLibrarySavedData::new, NAME);
	}

	public static DsLibrarySavedData load(CompoundTag tag) {
		DsLibrarySavedData data = new DsLibrarySavedData();
		if (tag == null) {
			return data;
		}
		data.airDefault = tag.getString("airDef");
		data.bomberDefault = tag.getString("bombDef");
		data.surfaceDefault = tag.getString("surfDef");
		ListTag list = tag.getList("p", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size() && data.programs.size() < MAX; i++) {
			DsLibraryEntry e = DsLibraryEntry.load(list.getCompound(i));
			if (e.name != null && !e.name.isBlank()) {
				data.programs.put(e.name, e);
			}
		}
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		tag.putString("airDef", airDefault == null ? "" : airDefault);
		tag.putString("bombDef", bomberDefault == null ? "" : bomberDefault);
		tag.putString("surfDef", surfaceDefault == null ? "" : surfaceDefault);
		ListTag list = new ListTag();
		for (DsLibraryEntry e : programs.values()) {
			if (e != null) {
				list.add(e.save());
			}
		}
		tag.put("p", list);
		return tag;
	}

	public List<DsLibraryEntry> list() {
		List<DsLibraryEntry> out = new ArrayList<>(programs.values());
		out.sort(Comparator.comparingLong((DsLibraryEntry e) -> e.time).reversed());
		return out;
	}

	public DsLibraryEntry getNamed(String name) {
		if (name == null || name.isBlank()) {
			return null;
		}
		return programs.get(name);
	}

	public void put(DsLibraryEntry entry) {
		if (entry == null || entry.name == null || entry.name.isBlank()) {
			return;
		}
		if (!programs.containsKey(entry.name) && programs.size() >= MAX) {
			return;
		}
		programs.put(entry.name, entry);
		setDirty();
	}

	public void remove(String name) {
		if (name == null) {
			return;
		}
		if (programs.remove(name) != null) {
			if (name.equals(airDefault)) {
				airDefault = "";
			}
			if (name.equals(bomberDefault)) {
				bomberDefault = "";
			}
			if (name.equals(surfaceDefault)) {
				surfaceDefault = "";
			}
			setDirty();
		}
	}

	public DsGraphProgram worldDefault(boolean air, boolean bomber) {
		String key;
		if (!air) {
			key = surfaceDefault;
		} else if (bomber) {
			key = bomberDefault;
		} else {
			key = airDefault;
		}
		DsLibraryEntry e = getNamed(key);
		if (e == null || e.program == null || e.program.isEmpty()) {
			return null;
		}
		return e.program;
	}
}
