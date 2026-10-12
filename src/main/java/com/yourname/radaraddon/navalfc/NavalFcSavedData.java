package com.yourname.radaraddon.navalfc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/** 按 VS 船 id 存射击计划。计算机只是终端。 */
public class NavalFcSavedData extends SavedData {

    public static final String DATA_NAME = "radaraddon_naval_fc";

    public final Map<Long, NavalFcBoard> boards = new HashMap<>();

    public static NavalFcSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                NavalFcSavedData::load, NavalFcSavedData::new, DATA_NAME);
    }

    public static NavalFcSavedData get(ServerLevel level) {
        return get(level.getServer());
    }

    public NavalFcBoard board(long shipId) {
        if (shipId == 0L) return new NavalFcBoard();
        return boards.computeIfAbsent(shipId, id -> {
            NavalFcBoard b = new NavalFcBoard();
            b.ownShipId = id;
            setDirty();
            return b;
        });
    }

    public static NavalFcSavedData load(CompoundTag t) {
        NavalFcSavedData d = new NavalFcSavedData();
        ListTag list = t.getList("ships", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag e = list.getCompound(i);
            long id = e.getLong("id");
            NavalFcBoard b = NavalFcBoard.load(e.getCompound("b"));
            b.ownShipId = id;
            d.boards.put(id, b);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        ListTag list = new ListTag();
        for (var e : boards.entrySet()) {
            CompoundTag row = new CompoundTag();
            row.putLong("id", e.getKey());
            row.put("b", e.getValue().save());
            list.add(row);
        }
        t.put("ships", list);
        return t;
    }
}
