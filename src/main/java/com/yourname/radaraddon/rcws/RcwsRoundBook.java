package com.yourname.radaraddon.rcws;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Per-dimension round lists. No Minecraft types, so occupancy is unit-testable. */
public final class RcwsRoundBook {

    public static final int CAP = 512;
    private static final Map<String, List<RcwsRound>> BY_DIM = new HashMap<>();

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

    public static void unload(String dim) {
        if (dim != null) BY_DIM.remove(dim);
    }

    public static void clearAll() {
        BY_DIM.clear();
    }

    public static Iterable<String> dims() {
        return BY_DIM.keySet();
    }
}
