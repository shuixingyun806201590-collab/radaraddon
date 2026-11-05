package com.yourname.radaraddon.radionet;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 战术电台内存索引。权威在 BE；查找只用这里的 snap，禁止半径 getBlockEntity。
 */
public final class RadioNetIndex {

    private static final Map<ResourceKey<Level>, ConcurrentHashMap<Long, RadioStationSnap>> BY_DIM =
            new ConcurrentHashMap<>();

    private RadioNetIndex() {}

    public static void put(ServerLevel sl, RadioStationSnap snap) {
        if (sl == null || snap == null || snap.pos == null) return;
        BY_DIM.computeIfAbsent(sl.dimension(), k -> new ConcurrentHashMap<>())
                .put(snap.pos.asLong(), snap.copy());
    }

    public static void remove(Level level, BlockPos pos) {
        if (level == null || pos == null) return;
        remove(level.dimension(), pos);
    }

    /** 按维度键删（背负电台换维度 / 摘下时，人可能已不在那个维度）。 */
    public static void remove(ResourceKey<Level> dim, BlockPos pos) {
        if (dim == null || pos == null) return;
        ConcurrentHashMap<Long, RadioStationSnap> m = BY_DIM.get(dim);
        if (m != null) m.remove(pos.asLong());
    }

    public static List<RadioStationSnap> all(ServerLevel sl) {
        if (sl == null) return List.of();
        ConcurrentHashMap<Long, RadioStationSnap> m = BY_DIM.get(sl.dimension());
        if (m == null || m.isEmpty()) return List.of();
        List<RadioStationSnap> out = new ArrayList<>(m.size());
        for (RadioStationSnap s : m.values()) {
            out.add(s.copy());
        }
        return out;
    }

    public static List<RadioStationSnap> sameIff(ServerLevel sl, int iff) {
        if (iff <= 0) return List.of();
        List<RadioStationSnap> out = new ArrayList<>();
        for (RadioStationSnap s : all(sl)) {
            if (s.iff == iff) out.add(s);
        }
        return out;
    }

    @Nullable
    public static RadioStationSnap get(ServerLevel sl, BlockPos pos) {
        if (sl == null || pos == null) return null;
        ConcurrentHashMap<Long, RadioStationSnap> m = BY_DIM.get(sl.dimension());
        if (m == null) return null;
        RadioStationSnap s = m.get(pos.asLong());
        return s == null ? null : s.copy();
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim != null) BY_DIM.remove(dim);
    }
}
