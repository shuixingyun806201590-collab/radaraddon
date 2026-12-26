package com.yourname.radaraddon.limb;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import net.minecraft.world.entity.LivingEntity;

/** Per-level server scratch space. Values in groups contain primitive IDs and clocks only. */
final class LimbInstinctPool {
    private final Long2ObjectOpenHashMap<LimbInstinctWatch> groups = new Long2ObjectOpenHashMap<>();
    final ArrayList<LivingEntity> near = new ArrayList<>(24);
    private long pruneAt;

    LimbInstinctWatch watch(long group, long now) {
        if (now >= pruneAt || now < pruneAt - 100) {
            groups.values().removeIf(w -> w.touched < now - 100 || w.touched > now);
            pruneAt = now + 100;
        }
        LimbInstinctWatch watch = groups.get(group);
        if (watch == null) {
            if (groups.size()>=1024) return null;
            watch = new LimbInstinctWatch();
            groups.put(group, watch);
        }
        return watch;
    }
}
