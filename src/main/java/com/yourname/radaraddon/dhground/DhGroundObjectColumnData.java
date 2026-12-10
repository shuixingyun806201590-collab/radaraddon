package com.yourname.radaraddon.dhground;

import net.minecraft.world.level.block.state.BlockState;

/** Detached, half-open world-height segment. Air with lighting is meaningful and must be retained on import. */
public record DhGroundObjectColumnData(int bottom, int top, BlockState state, int skyLight, int blockLight) {
    public DhGroundObjectColumnData {
        if (top <= bottom || state == null || skyLight < 0 || skyLight > 15 || blockLight < 0 || blockLight > 15)
            throw new IllegalArgumentException("Invalid imported object column segment");
    }
}
