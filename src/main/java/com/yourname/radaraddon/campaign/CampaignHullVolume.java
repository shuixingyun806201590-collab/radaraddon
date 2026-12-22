package com.yourname.radaraddon.campaign;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Inclusive world-space or shipyard box. Never ticket, join, or read back through Level. */
final class CampaignHullVolume {
    private CampaignHullVolume() {}

    /** -1 is unavailable, distinct from empty. An unavailable spawn volume must remain blocked. */
    static int scan(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1,
                    boolean stopAtFirst, boolean ignoreFluid) {
        if (y0 > y1) return 0;
        int blocks = 0;
        int first = Math.max(y0 >> 4, level.getMinSection());
        int last = Math.min(y1 >> 4, level.getMaxSection() - 1);
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            int left = Math.max(0, x0 - (cx << 4)), right = Math.min(15, x1 - (cx << 4));
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) return -1;
                int near = Math.max(0, z0 - (cz << 4)), far = Math.min(15, z1 - (cz << 4));
                for (int sy = first; sy <= last; sy++) {
                    LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                    if (section.hasOnlyAir()) continue;
                    int bottom = Math.max(0, y0 - (sy << 4)), top = Math.min(15, y1 - (sy << 4));
                    for (int y = bottom; y <= top; y++)
                        for (int z = near; z <= far; z++)
                            for (int x = left; x <= right; x++) {
                                var state = section.getBlockState(x, y, z);
                                if (state.isAir() || (ignoreFluid && !state.getFluidState().isEmpty())) continue;
                                if (stopAtFirst) return 1;
                                blocks++;
                            }
                }
            }
        }
        return blocks;
    }
}
