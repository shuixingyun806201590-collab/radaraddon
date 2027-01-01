package com.yourname.radaraddon.company.strike;

import java.util.function.IntBinaryOperator;

/** 仅统计目标多边形内的建筑采样柱，空地及未施工的柱仍计入分母。 */
public final class StrikeFootprint {
    public static final int STEP = 4;
    private StrikeFootprint() {}

    public static boolean sufficient(StrikeTarget t, IntBinaryOperator building) {
        int minX = t.px[0], maxX = minX, minZ = t.pz[0], maxZ = minZ;
        for (int i = 1; i < t.verts(); i++) {
            minX = Math.min(minX, t.px[i]);
            maxX = Math.max(maxX, t.px[i]);
            minZ = Math.min(minZ, t.pz[i]);
            maxZ = Math.max(maxZ, t.pz[i]);
        }
        if ((long)maxX - minX > 128 || (long)maxZ - minZ > 128 || Math.abs(t.cx) > 30_000_000 || Math.abs(t.cz) > 30_000_000)
            return false;
        int total = 0, count = 0;
        for (int z = Math.floorDiv(minZ, STEP) * STEP; z < maxZ; z += STEP) {
            for (int x = Math.floorDiv(minX, STEP) * STEP; x < maxX; x += STEP) {
                if (!t.contains(x + .5, z + .5)) continue;
                total++;
                if (building.applyAsInt(x, z) > 0) count++;
            }
        }
        return count >= 8 && count * 100 >= total * 8;
    }
}
