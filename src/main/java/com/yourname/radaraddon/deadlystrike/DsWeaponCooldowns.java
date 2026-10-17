package com.yourname.radaraddon.deadlystrike;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Only accepted-fire timers, scoped to the saved dimension. No ammunition or fire commands. */
public final class DsWeaponCooldowns extends SavedData {
    private static final String NAME = "radaraddon_ds_weapon_cooldowns";
    private static final int CAP = 1024;
    private final Map<Long, long[]> timers = new LinkedHashMap<>();

    public static DsWeaponCooldowns get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(DsWeaponCooldowns::load, DsWeaponCooldowns::new, NAME);
    }

    public boolean cooling(long ship, long now) {
        long[] timer = timers.get(ship);
        if (timer == null) {
            timers.entrySet().removeIf(e -> now >= e.getValue()[1]);
            return timers.size() >= CAP;
        }
        if (now < timer[0]) {
            long remaining = timer[1] - timer[0];
            timer[0] = now; timer[1] = now + remaining; setDirty();
        }
        if (now < timer[1]) return true;
        timers.remove(ship); setDirty(); return false;
    }

    public void fired(long ship, long now, long until) {
        timers.entrySet().removeIf(e -> now >= e.getValue()[1]);
        if (timers.size() >= CAP && !timers.containsKey(ship)) return;
        timers.put(ship, new long[]{now, Math.max(now, until)}); setDirty();
    }

    public void forget(long ship) { if (timers.remove(ship) != null) setDirty(); }

    public static DsWeaponCooldowns load(CompoundTag tag) {
        DsWeaponCooldowns result = new DsWeaponCooldowns();
        ListTag list = tag.getList("timers", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(CAP, list.size()); i++) {
            CompoundTag entry = list.getCompound(i);
            long ship = entry.getLong("ship"), born = entry.getLong("born"), until = entry.getLong("until");
            if (ship > 0 && born >= 0 && until >= born && until - born <= 72000)
                result.timers.put(ship, new long[]{born, until});
        }
        return result;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (var timer : timers.entrySet()) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("ship", timer.getKey()); entry.putLong("born", timer.getValue()[0]);
            entry.putLong("until", timer.getValue()[1]); list.add(entry);
        }
        tag.put("timers", list); return tag;
    }
}
