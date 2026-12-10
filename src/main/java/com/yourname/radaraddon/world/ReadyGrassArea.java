package com.yourname.radaraddon.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Strengthens only grass random-tick residency checks; it never changes the global ticket/hasChunk contract. */
public final class ReadyGrassArea {
    private ReadyGrassArea() {}

    public static boolean ready(ServerLevel level, BlockPos pos, int radius) {
        if (level.getClass() != ServerLevel.class || !level.getServer().isSameThread()
                || (radius != 1 && radius != 3)) return true;
        int minX = (int) (((long) pos.getX() - radius) >> 4);
        int maxX = (int) (((long) pos.getX() + radius) >> 4);
        int minZ = (int) (((long) pos.getZ() - radius) >> 4);
        int maxZ = (int) (((long) pos.getZ() + radius) >> 4);
        for (int cx = minX; cx <= maxX; cx++) for (int cz = minZ; cz <= maxZ; cz++)
            if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
        return true;
    }
}
