package com.yourname.radaraddon.gal;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

public class GalSavedData extends SavedData {

    public static final String DATA_NAME = "radaraddon_gal";
    public final List<GalScript> scripts = new ArrayList<>();

    public static GalSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(GalSavedData::load, GalSavedData::new, DATA_NAME);
    }

    public GalScript byId(String id) {
        if (id == null || id.isBlank()) return null;
        for (GalScript s : scripts) {
            if (id.equals(s.id)) return s;
        }
        return null;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (GalScript s : scripts) {
            if (s.builtin) continue;
            CompoundTag t = new CompoundTag();
            t.putString("json", s.toJson());
            list.add(t);
        }
        tag.put("scripts", list);
        return tag;
    }

    public static GalSavedData load(CompoundTag tag) {
        GalSavedData d = new GalSavedData();
        ListTag list = tag.getList("scripts", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            GalScript s = GalScript.fromJson(list.getCompound(i).getString("json"));
            if (s != null) d.scripts.add(s);
        }
        return d;
    }
}
