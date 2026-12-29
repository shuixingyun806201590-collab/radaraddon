package com.yourname.radaraddon.bread.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** Same single rail and trigger as type two. The alternate light rounds belong to the older rails only. */
public final class CloseMissile3rackBlock extends CloseMissile2rackBlock {
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }
}
