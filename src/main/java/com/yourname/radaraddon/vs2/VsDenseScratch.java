package com.yourname.radaraddon.vs2;

import org.valkyrienskies.core.apigame.world.chunks.BlockType;

/** A single spare mixed-section buffer. Only the server thread borrows it. */
final class VsDenseScratch {
    private static BlockType[] idle;

    private VsDenseScratch() {}

    static BlockType[] take() {
        BlockType[] result = idle;
        idle = null; // Reentry must get its own array until the outer builder has consumed every slot.
        return result == null ? new BlockType[4096] : result;
    }

    static void giveBack(BlockType[] used) {
        idle = used;
    }

    static void clear() {
        idle = null;
    }
}
