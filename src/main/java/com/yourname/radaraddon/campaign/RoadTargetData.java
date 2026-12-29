package com.yourname.radaraddon.campaign;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

final class RoadTargetData extends SavedData {
    final Map<Integer, RoadTargetSite> sites = new LinkedHashMap<>();
    private final Long2ObjectOpenHashMap<RoadTargetSite> byChunk = new Long2ObjectOpenHashMap<>();
    final java.util.LinkedHashSet<RoadTargetSite> hits = new java.util.LinkedHashSet<>();
    private CompoundTag foreign;
    // World-local planning state. Neither chunk requests nor explosion references go to disk.
    final UUID owner = UUID.randomUUID();
    final Map<Vec3, RoadTargetShot> launches = new LinkedHashMap<>();
    RoadTargetWork work;
    long nextSearch;
    int zone, edge, sample, cycle, audit;

    static RoadTargetData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(RoadTargetData::load, RoadTargetData::new,
                "radaraddon_campaign_road_targets");
    }

    boolean readOnly() { return foreign != null; }

    void add(RoadTargetSite site) {
        if (sites.putIfAbsent(site.slot, site) != null) return;
        for (int x = (site.x - 4) >> 4; x <= (site.x + 4) >> 4; x++)
            for (int z = (site.z - 4) >> 4; z <= (site.z + 4) >> 4; z++)
                byChunk.put(ChunkPos.asLong(x, z), site);
    }

    RoadTargetSite at(int x, int z) {
        var site = byChunk.get(ChunkPos.asLong(x >> 4, z >> 4));
        return site != null && site.excludes(x, z, 0) ? site : null;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        if (foreign != null) return foreign.copy();
        tag.putInt("version", 1);
        var list = new ListTag();
        for (var site : sites.values()) list.add(site.save());
        tag.put("sites", list);
        return tag;
    }

    static RoadTargetData load(CompoundTag tag) {
        var data = new RoadTargetData();
        if (tag.getInt("version") != 1) {
            data.foreign = tag.copy();
            return data;
        }
        for (var entry : tag.getList("sites", Tag.TAG_COMPOUND)) {
            var site = RoadTargetSite.load((CompoundTag) entry);
            if (site != null) data.add(site);
        }
        return data;
    }
}
