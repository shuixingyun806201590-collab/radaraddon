package com.yourname.radaraddon.deadlystrike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 世界存档里的命名作战程序。 */
public final class DsLibrarySavedData extends SavedData {

	public static final String NAME = "radaraddon_ds_library";
	public static final int MAX = DsLibraryCatalog.MAX;

	public final DsLibraryCatalog index = new DsLibraryCatalog();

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
		data.index.airDefault = tag.getString("airDef");
		data.index.bomberDefault = tag.getString("bombDef");
		data.index.surfaceDefault = tag.getString("surfDef");
		ListTag list = tag.getList("p", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size() && data.index.programs.size() < MAX; i++) {
			DsLibraryEntry e = DsLibraryEntry.load(list.getCompound(i));
			if (e.name != null && !e.name.isBlank()) {
				data.index.put(e.name, e);
			}
		}
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		tag.putString("airDef", dataOrEmpty(index.airDefault));
		tag.putString("bombDef", dataOrEmpty(index.bomberDefault));
		tag.putString("surfDef", dataOrEmpty(index.surfaceDefault));
		ListTag list = new ListTag();
		for (Object value : index.values()) {
			if (value instanceof DsLibraryEntry e) {
				list.add(e.save());
			}
		}
		tag.put("p", list);
		return tag;
	}

	public List<DsLibraryEntry> list() {
		List<DsLibraryEntry> out = new ArrayList<>();
		for (Object value : index.values()) {
			if (value instanceof DsLibraryEntry e) {
				out.add(e);
			}
		}
		out.sort(Comparator.comparingLong((DsLibraryEntry e) -> e.time).reversed());
		return out;
	}

	public DsLibraryEntry getNamed(String name) {
		Object value = index.get(name);
		return value instanceof DsLibraryEntry e ? e : null;
	}

	/** False when the name is blank or the library already holds {@link #MAX} other programs. */
	public boolean put(DsLibraryEntry entry) {
		if (entry == null || !index.put(entry.name, entry)) {
			return false;
		}
		setDirty();
		return true;
	}

	/** Keeps air, bomber and surface defaults pointed at this program. */
	public boolean rename(String from, String to) {
		DsLibraryEntry entry = getNamed(from);
		if (!index.rename(from, to)) {
			return false;
		}
		if (entry != null) {
			entry.name = to;
		}
		setDirty();
		return true;
	}

	public void remove(String name) {
		if (index.remove(name)) {
			setDirty();
		}
	}

	private static String dataOrEmpty(String value) {
		return value == null ? "" : value;
	}

	public DsGraphProgram worldDefault(boolean air, boolean bomber) {
		String key;
		if (!air) {
			key = index.surfaceDefault;
		} else if (bomber) {
			key = index.bomberDefault;
		} else {
			key = index.airDefault;
		}
		DsLibraryEntry e = getNamed(key);
		if (e == null || e.program == null || e.program.isEmpty()) {
			return null;
		}
		return e.program;
	}
}
