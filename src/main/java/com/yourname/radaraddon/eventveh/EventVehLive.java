package com.yourname.radaraddon.eventveh;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * PL-010 在场活动实例：每个玩家同时最多 1 辆。主船 + ControlCraft 附属船 id 都进防复制索引。顶层类。
 */
public final class EventVehLive {

    public UUID player;
    public String playerName = "";
    public UUID entryId;
    public long shipId;
    public String dim = "";
    public final List<Long> companions = new ArrayList<>();

    public List<Long> allIds() {
        List<Long> out = new ArrayList<>(companions.size() + 1);
        out.add(shipId);
        out.addAll(companions);
        return out;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("P", player);
        t.putString("PN", playerName == null ? "" : playerName);
        if (entryId != null) t.putUUID("E", entryId);
        t.putLong("S", shipId);
        t.putString("Dim", dim == null ? "" : dim);
        long[] c = new long[companions.size()];
        for (int i = 0; i < c.length; i++) c[i] = companions.get(i);
        t.put("C", new LongArrayTag(c));
        return t;
    }

    public static EventVehLive load(CompoundTag t) {
        if (t == null || !t.hasUUID("P") || t.getLong("S") <= 0L) return null;
        EventVehLive l = new EventVehLive();
        l.player = t.getUUID("P");
        l.playerName = t.getString("PN");
        l.entryId = t.hasUUID("E") ? t.getUUID("E") : null;
        l.shipId = t.getLong("S");
        l.dim = t.getString("Dim");
        for (long c : t.getLongArray("C")) if (c > 0L && l.companions.size() < 64) l.companions.add(c);
        return l;
    }
}
