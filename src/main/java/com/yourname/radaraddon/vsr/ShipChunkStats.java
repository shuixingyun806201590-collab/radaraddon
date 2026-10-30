package com.yourname.radaraddon.vsr;

import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** VSR-1 probe helper (both sides): non-empty section count and non-air block count of one chunk. Diagnostics only. */
public final class ShipChunkStats {
    private ShipChunkStats() {}

    /** {non-empty sections, non-air blocks}. Scans 4096 states per non-empty section: probe commands only. */
    public static int[] of(LevelChunk chunk) {
        int sections = 0, blocks = 0;
        for (LevelChunkSection section : chunk.getSections()) {
            if (section == null || section.hasOnlyAir()) continue;
            sections++;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (!section.getBlockState(x, y, z).isAir()) blocks++;
                    }
                }
            }
        }
        return new int[]{sections, blocks};
    }
}
