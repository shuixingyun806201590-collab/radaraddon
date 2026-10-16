package com.yourname.radaraddon;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/** 每维一份船 IFF。键 {@code radaraddon_iff}。code 0 是清码墓碑，不是缺条目。 */
public final class IffSavedData extends SavedData {

    public static final String NAME = "radaraddon_iff";
    public static final int VERSION = 1;

    private final Map<Long, IffEntry> ships = new HashMap<>();

    public IffSavedData() {}

    public static IffSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(IffSavedData::load, IffSavedData::new, NAME);
    }

    public static IffSavedData load(CompoundTag tag) {
        IffSavedData data = new IffSavedData();
        if (tag == null) return data;
        ListTag list = tag.getList("ships", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag row = list.getCompound(i);
            long id = row.getLong("id");
            if (id == 0L) continue;
            data.ships.put(id, new IffEntry(row.getInt("code"), row.getString("src"), row.getLong("t")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("v", VERSION);
        ListTag list = new ListTag();
        for (Map.Entry<Long, IffEntry> e : ships.entrySet()) {
            IffEntry row = e.getValue();
            CompoundTag t = new CompoundTag();
            t.putLong("id", e.getKey());
            t.putInt("code", row.code);
            t.putString("src", row.source == null ? "" : row.source);
            t.putLong("t", row.gameTime);
            list.add(t);
        }
        tag.put("ships", list);
        return tag;
    }

    public IffEntry find(long shipId) {
        return ships.get(shipId);
    }

    public void put(long shipId, IffEntry entry) {
        ships.put(shipId, entry);
        setDirty();
    }

    public void copyInto(Map<Long, IffEntry> dest) {
        dest.putAll(ships);
    }
}
