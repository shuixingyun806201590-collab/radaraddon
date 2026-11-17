package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * CREW-P1 card 3.1 / 3.3: seat id -> where that seat's block entity is loaded right now. Several entries per id are allowed
 * (VS places the copy before it clears the original; blueprints can duplicate an id); a removal drops only the entry at the same
 * position. Only loaded block entities are in here (onLoad / setRemoved / onChunkUnloaded). Server thread only; cleared on
 * server stop and level unload. Top-level.
 */
public final class CrewSeatIndex {
    private CrewSeatIndex() {}

    private static final Map<UUID, List<CrewSeatWhere>> BY_ID = new HashMap<>();

    public static void add(UUID id, ResourceKey<Level> dim, BlockPos pos) {
        if (id == null || dim == null || pos == null) return;
        List<CrewSeatWhere> l = BY_ID.computeIfAbsent(id, k -> new ArrayList<>(2));
        CrewSeatWhere w = new CrewSeatWhere(dim, pos.immutable());
        if (!l.contains(w)) l.add(w);
    }

    public static void remove(UUID id, ResourceKey<Level> dim, BlockPos pos) {
        if (id == null || dim == null || pos == null) return;
        List<CrewSeatWhere> l = BY_ID.get(id);
        if (l == null) return;
        l.remove(new CrewSeatWhere(dim, pos));
        if (l.isEmpty()) BY_ID.remove(id);
    }

    public static List<CrewSeatWhere> find(UUID id) {
        List<CrewSeatWhere> l = id == null ? null : BY_ID.get(id);
        return l == null ? List.of() : List.copyOf(l);
    }

    public static void clearLevel(ResourceKey<Level> dim) {
        BY_ID.values().forEach(l -> l.removeIf(w -> w.dim().equals(dim)));
        BY_ID.values().removeIf(List::isEmpty);
    }

    public static void clear() {
        BY_ID.clear();
    }

    public static int size() {
        int n = 0;
        for (List<CrewSeatWhere> l : BY_ID.values()) n += l.size();
        return n;
    }
}
