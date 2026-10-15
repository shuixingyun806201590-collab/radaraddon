package com.yourname.radaraddon.rcws;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Per-dimension round lists. No Minecraft types, so occupancy is unit-testable. */
public final class RcwsRoundBook {

    public static final int CAP = 512;
    public static final int TICK = 256;
    private static final Map<String, List<RcwsRound>> BY_DIM = new HashMap<>();
    private static final Map<String, Integer> CURSOR = new HashMap<>();

    private RcwsRoundBook() {}

    public static int count(String dim) {
        List<RcwsRound> list = BY_DIM.get(dim);
        return list == null ? 0 : list.size();
    }

    public static boolean canAccept(String dim) {
        return count(dim) < CAP;
    }

    public static boolean occupy(String dim, RcwsRound round) {
        if (dim == null || round == null) return false;
        List<RcwsRound> list = BY_DIM.computeIfAbsent(dim, k -> new ArrayList<>());
        if (list.size() >= CAP) return false;
        list.add(round);
        return true;
    }

    public static List<RcwsRound> list(String dim) {
        return BY_DIM.computeIfAbsent(dim, k -> new ArrayList<>());
    }

    /**
     * At most {@code cap} rounds this tick, round-robin from a per-dimension cursor.
     * Deferred rounds stay in the book; they are not dropped or sped up.
     */
    public static List<RcwsRound> take(String dim, int cap) {
        List<RcwsRound> list = BY_DIM.get(dim);
        if (list == null || list.isEmpty() || cap <= 0) return List.of();
        int n = list.size();
        int start = Math.floorMod(CURSOR.getOrDefault(dim, 0), n);
        int count = Math.min(cap, n);
        List<RcwsRound> out = new ArrayList<>(count);
        for (int k = 0; k < count; k++) {
            out.add(list.get((start + k) % n));
        }
        CURSOR.put(dim, start + count);
        return out;
    }

    public static void remove(String dim, RcwsRound round) {
        List<RcwsRound> list = BY_DIM.get(dim);
        if (list != null) list.remove(round);
    }

    public static void unload(String dim) {
        if (dim != null) {
            BY_DIM.remove(dim);
            CURSOR.remove(dim);
        }
    }

    public static void clearAll() {
        BY_DIM.clear();
        CURSOR.clear();
    }

    public static Iterable<String> dims() {
        return BY_DIM.keySet();
    }
}
