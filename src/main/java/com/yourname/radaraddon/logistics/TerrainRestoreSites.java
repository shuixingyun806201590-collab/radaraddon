package com.yourname.radaraddon.logistics;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Include unfinished and disabled sites. Their foundations and hand-marked zones still belong to players. */
public final class TerrainRestoreSites {
    private TerrainRestoreSites() {}

    public static boolean reserved(ServerLevel level, int x, int z) {
        return reserved(SupplyBook.get(level), x, z);
    }

    static boolean reserved(SupplyBook book, int x, int z) {
        if (book.locked()) return true;
        for (SupplyPost site : book.posts.values()) {
            if (site.sea()) continue;
            if (near(site.core, x, z, SupplyRules.RADIUS) ||
                    near(site.airport, x, z, SupplyRules.AIRFIELD) ||
                    near(site.barracks, x, z, SupplyRules.AIRFIELD)) return true;
        }
        return false;
    }

    private static boolean near(BlockPos p, int x, int z, int radius) {
        if (p == null) return false;
        long dx = (long)p.getX() - x, dz = (long)p.getZ() - z;
        return dx * dx + dz * dz <= (long)radius * radius;
    }
}
