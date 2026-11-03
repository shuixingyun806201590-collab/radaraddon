package com.yourname.radaraddon.eventveh;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * PL-010 活动库条目元数据（蓝图本体在服务器文件 {@code <world>/radaraddon/event_vehicles/<id>.nbt}）。
 * 顶层类。
 */
public final class EventVehEntry {

    public UUID id;
    public String name = "";
    public int blocks;
    public int sizeX, sizeY, sizeZ;
    public String createdBy = "";
    public long createdAt;
    /** 绑定玩家名（小写，≤16 个）。 */
    public final List<String> bound = new ArrayList<>();

    public boolean isBound(String playerLower) {
        return playerLower != null && bound.contains(playerLower);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", id);
        t.putString("Name", name == null ? "" : name);
        t.putInt("Blocks", blocks);
        t.putInt("SX", sizeX);
        t.putInt("SY", sizeY);
        t.putInt("SZ", sizeZ);
        t.putString("By", createdBy == null ? "" : createdBy);
        t.putLong("At", createdAt);
        ListTag l = new ListTag();
        for (String s : bound) l.add(StringTag.valueOf(s));
        t.put("Bound", l);
        return t;
    }

    public static EventVehEntry load(CompoundTag t) {
        if (t == null || !t.hasUUID("Id")) return null;
        EventVehEntry e = new EventVehEntry();
        e.id = t.getUUID("Id");
        String n = EventVehRules.sanitizeName(t.getString("Name"));
        e.name = n == null ? "?" : n;
        e.blocks = Math.max(0, t.getInt("Blocks"));
        e.sizeX = Math.max(0, t.getInt("SX"));
        e.sizeY = Math.max(0, t.getInt("SY"));
        e.sizeZ = Math.max(0, t.getInt("SZ"));
        e.createdBy = t.getString("By");
        e.createdAt = t.getLong("At");
        ListTag l = t.getList("Bound", Tag.TAG_STRING);
        for (int i = 0; i < l.size() && e.bound.size() < EventVehRules.MAX_BINDS; i++) {
            String p = EventVehRules.normPlayer(l.getString(i));
            if (p != null && !e.bound.contains(p)) e.bound.add(p);
        }
        return e;
    }
}
