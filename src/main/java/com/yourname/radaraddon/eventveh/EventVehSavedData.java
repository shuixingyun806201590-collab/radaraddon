package com.yourname.radaraddon.eventveh;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * PL-010 活动载具存档（主世界一份，新键 {@code radaraddon_event_vehicles}；不改任何旧存档格式）。
 * 缺键 = 默认值：总开关、非 OP 使用与采集均关闭、冷却 30 s、超距 300 格。
 * 顶层类。
 */
public final class EventVehSavedData extends SavedData {

    public static final String NAME = "radaraddon_event_vehicles";

    public boolean enabled = false;
    public boolean nonOpAllowed = false;
    public boolean captureMode = false;
    public int leashBlocks = EventVehRules.LEASH_DEFAULT;
    public int cooldownSec = EventVehRules.COOLDOWN_DEFAULT;

    public final Map<UUID, EventVehEntry> entries = new LinkedHashMap<>();
    public final EventVehZone[] zones = {new EventVehZone(), new EventVehZone()};
    public long anchorShipId;
    public String anchorDim = "";
    public String anchorName = "";
    public final Map<UUID, EventVehLive> live = new HashMap<>();
    /** 玩家 → 冷却结束时刻（墙钟毫秒，重启后保留）。 */
    public final Map<UUID, Long> cooldownUntil = new HashMap<>();
    /** 玩家 → 上次主动召唤时刻（10 s 防连点，瞬态不存档）。 */
    public final Map<UUID, Long> lastSummon = new HashMap<>();

    void setEnabled(boolean on) {
        // A disabled older save may still carry the former capture default.
        if (!on || !enabled) captureMode = false;
        enabled = on;
        setDirty();
    }

    public static EventVehSavedData get(MinecraftServer server) {
        EventVehSavedData d = server.overworld().getDataStorage()
                .computeIfAbsent(EventVehSavedData::load, EventVehSavedData::new, NAME);
        return d;
    }

    public static EventVehSavedData load(CompoundTag tag) {
        EventVehSavedData d = new EventVehSavedData();
        d.enabled = tag.getBoolean("Enabled");
        d.nonOpAllowed = tag.getBoolean("NonOp");
        d.captureMode = tag.getBoolean("Capture");
        d.leashBlocks = tag.contains("Leash") ? EventVehRules.clampLeash(tag.getInt("Leash")) : EventVehRules.LEASH_DEFAULT;
        d.cooldownSec = tag.contains("Cooldown") ? EventVehRules.clampCooldown(tag.getInt("Cooldown"))
                : EventVehRules.COOLDOWN_DEFAULT;
        ListTag el = tag.getList("Entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < el.size() && d.entries.size() < EventVehRules.MAX_ENTRIES; i++) {
            EventVehEntry e = EventVehEntry.load(el.getCompound(i));
            if (e != null) d.entries.put(e.id, e);
        }
        ListTag zl = tag.getList("Zones", Tag.TAG_COMPOUND);
        for (int i = 0; i < d.zones.length && i < zl.size(); i++) d.zones[i] = EventVehZone.load(zl.getCompound(i));
        d.anchorShipId = Math.max(0L, tag.getLong("AnchorShip"));
        d.anchorDim = tag.getString("AnchorDim");
        d.anchorName = tag.getString("AnchorName");
        ListTag ll = tag.getList("Live", Tag.TAG_COMPOUND);
        for (int i = 0; i < ll.size(); i++) {
            EventVehLive l = EventVehLive.load(ll.getCompound(i));
            if (l != null) d.live.put(l.player, l);
        }
        ListTag cl = tag.getList("Cooldowns", Tag.TAG_COMPOUND);
        for (int i = 0; i < cl.size(); i++) {
            CompoundTag c = cl.getCompound(i);
            if (c.hasUUID("P")) d.cooldownUntil.put(c.getUUID("P"), c.getLong("U"));
        }
        d.reindex();
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putBoolean("Enabled", enabled);
        tag.putBoolean("NonOp", nonOpAllowed);
        tag.putBoolean("Capture", captureMode);
        tag.putInt("Leash", leashBlocks);
        tag.putInt("Cooldown", cooldownSec);
        ListTag el = new ListTag();
        for (EventVehEntry e : entries.values()) el.add(e.save());
        tag.put("Entries", el);
        ListTag zl = new ListTag();
        for (EventVehZone z : zones) zl.add(z.save());
        tag.put("Zones", zl);
        tag.putLong("AnchorShip", anchorShipId);
        tag.putString("AnchorDim", anchorDim == null ? "" : anchorDim);
        tag.putString("AnchorName", anchorName == null ? "" : anchorName);
        ListTag ll = new ListTag();
        for (EventVehLive l : live.values()) ll.add(l.save());
        tag.put("Live", ll);
        ListTag cl = new ListTag();
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Long> c : cooldownUntil.entrySet()) {
            if (c.getValue() == null || c.getValue() <= now) continue;
            CompoundTag t = new CompoundTag();
            t.putUUID("P", c.getKey());
            t.putLong("U", c.getValue());
            cl.add(t);
        }
        tag.put("Cooldowns", cl);
        return tag;
    }

    /** 把在场实例船 id 全部写进索引（读档/清理后调用）。 */
    public void reindex() {
        EventVehIndex.clear();
        for (EventVehLive l : live.values()) EventVehIndex.addAll(l.ships);
    }

    public EventVehLive removeLive(UUID player) {
        EventVehLive l = live.remove(player);
        if (l != null) {
            EventVehIndex.removeAll(l.ships);
            setDirty();
        }
        return l;
    }

    public void putLive(EventVehLive l) {
        EventVehLive old = live.put(l.player, l);
        if (old != null) EventVehIndex.removeAll(old.ships);
        EventVehIndex.addAll(l.ships);
        setDirty();
    }

    public long cooldownLeftMs(UUID player, long now) {
        Long u = cooldownUntil.get(player);
        return u == null ? 0L : EventVehRules.cooldownLeftMs(u, now);
    }
}
