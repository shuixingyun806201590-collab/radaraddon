package com.yourname.radaraddon.eventveh;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * PL-010 在场活动实例：每个玩家同时最多 1 辆。ships = VMod 放出的全部船（主船 + 相连的船）。顶层类。
 */
public final class EventVehLive {

    public UUID player;
    public String playerName = "";
    public UUID entryId;
    public String dim = "";
    public final List<Long> ships = new ArrayList<>();

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("P", player);
        t.putString("PN", playerName == null ? "" : playerName);
        if (entryId != null) t.putUUID("E", entryId);
        t.putString("Dim", dim == null ? "" : dim);
        long[] c = new long[ships.size()];
        for (int i = 0; i < c.length; i++) c[i] = ships.get(i);
        t.put("S", new LongArrayTag(c));
        return t;
    }

    public static EventVehLive load(CompoundTag t) {
        if (t == null || !t.hasUUID("P")) return null;
        EventVehLive l = new EventVehLive();
        l.player = t.getUUID("P");
        l.playerName = t.getString("PN");
        l.entryId = t.hasUUID("E") ? t.getUUID("E") : null;
        l.dim = t.getString("Dim");
        for (long c : t.getLongArray("S")) if (c > 0L && l.ships.size() < 64) l.ships.add(c);
        return l.ships.isEmpty() ? null : l;
    }
}
