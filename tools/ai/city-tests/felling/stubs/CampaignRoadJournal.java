package com.yourname.radaraddon.campaign;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Offline stand-in for the game's CampaignRoadJournal: what was placed where (the builder's note). */
final class CampaignRoadJournal {
    final Long2IntOpenHashMap placed = new Long2IntOpenHashMap();

    void note(BlockPos pos, BlockState before, BlockState after) {
        placed.put(pos.asLong(), Block.getId(after));
    }
}
