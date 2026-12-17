package com.yourname.radaraddon.campaign.city;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reproduce the old final span pass before retiring wires, preserving saved construction order. */
public final class CityTramWires {
    private CityTramWires() {}

    /** The links ({x, y, z}) of every span wire of the plan not held by two masts. */
    public static List<int[]> loose(CityPlan plan) {
        Set<Long> seen = new HashSet<>();
        List<int[]> out = new ArrayList<>();
        plan.forEach((x, y, z, st) -> {
            if (!st.startsWith("minecraft:chain[") || !span(plan, x, y, z) || seen.contains(key(x, y, z))) return;
            List<int[]> links = new ArrayList<>();
            Set<Long> masts = new HashSet<>();
            ArrayDeque<int[]> q = new ArrayDeque<>();
            q.add(new int[]{x, z});
            seen.add(key(x, y, z));
            while (!q.isEmpty()) {
                int[] c = q.poll();
                links.add(new int[]{c[0], y, c[1]});
                for (int dx = -1; dx <= 1; dx++)
                    for (int dz = -1; dz <= 1; dz++) {
                        int qx = c[0] + dx, qz = c[1] + dz;
                        if (mast(plan, qx, y, qz)) masts.add(key(qx, y, qz));
                        if (span(plan, qx, y, qz) && seen.add(key(qx, y, qz))) q.add(new int[]{qx, qz});
                    }
            }
            if (links.size() >= 3 && masts.size() < 2) out.addAll(links);   // fewer than 3: a contact wire's link at a corner
        });
        return out;
    }

    /** A chain 8 over the street's level in its column: a span wire's link. */
    static boolean span(CityPlan plan, int x, int y, int z) {
        String b = plan.get(x, y, z);
        if (b == null || !b.startsWith("minecraft:chain[")) return false;
        Integer lev = plan.street.get(CityPlan.cell(x, z));
        return lev != null && y == lev + 8;
    }

    static boolean mast(CityPlan plan, int x, int y, int z) {
        String b = plan.get(x, y, z);
        return b != null && b.startsWith("minecraft:polished_blackstone_wall");
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3ffffff) << 38) | ((long) (z & 0x3ffffff) << 12) | (y & 0xfff);
    }
}
