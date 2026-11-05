package com.yourname.radaraddon.munitions;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * CLU-1: ground height under a cluster canister for its HOB fuze. World heightmap MOTION_BLOCKING (water counts, ships do not),
 * loaded chunks only (never loads); NaN when the column is not loaded (the fuze then falls back to its timer). The NB-1
 * bombsight reads the same column the same way (NordenSightBlockEntity.groundY). Top-level class.
 */
public final class ClusterHobGround {
    private ClusterHobGround() {}

    public static double groundY(ServerLevel sl, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (!sl.hasChunk(bx >> 4, bz >> 4)) return Double.NaN;
        return sl.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
    }
}
