package com.yourname.radaraddon.minefield;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** 每维度一份幽灵雷场。 */
public final class GhostMineSavedData extends SavedData {
    public static final String NAME = "radaraddon_ghost_mines";
    public static final int MAX = 2048;

    public int nextId = 1;
    public int pulseCursor;
    public final Int2ObjectOpenHashMap<GhostMine> byId = new Int2ObjectOpenHashMap<>();
    public final Long2ObjectOpenHashMap<IntArrayList> byChunk = new Long2ObjectOpenHashMap<>();

    public static GhostMineSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(GhostMineSavedData::load, GhostMineSavedData::new, NAME);
    }

    public static GhostMineSavedData load(CompoundTag tag) {
        GhostMineSavedData d = new GhostMineSavedData();
        d.nextId = Math.max(1, tag.getInt("next"));
        ListTag list = tag.getList("m", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && d.byId.size() < MAX; i++) {
            GhostMine m = GhostMine.load(list.getCompound(i));
            if (m != null) d.put(m, false);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("next", nextId);
        ListTag list = new ListTag();
        for (GhostMine m : byId.values()) {
            list.add(m.save());
        }
        tag.put("m", list);
        return tag;
    }

    public void put(GhostMine m, boolean dirty) {
        if (m == null) return;
        GhostMine old = byId.put(m.id, m);
        if (old != null) unindex(old);
        byChunk.computeIfAbsent(m.chunkKey(), k -> new IntArrayList()).add(m.id);
        if (dirty) setDirty();
    }

    public void remove(int id) {
        GhostMine old = byId.remove(id);
        if (old != null) {
            unindex(old);
            setDirty();
        }
    }

    private void unindex(GhostMine m) {
        IntArrayList list = byChunk.get(m.chunkKey());
        if (list == null) return;
        list.rem(m.id);
        if (list.isEmpty()) byChunk.remove(m.chunkKey());
    }

    public int allocId() {
        int id = nextId++;
        if (nextId <= 0) nextId = 1;
        setDirty();
        return id;
    }
}
