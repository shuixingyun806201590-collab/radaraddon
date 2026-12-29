package com.yourname.radaraddon.tank;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class TankPanoramicSightBlock extends TankStationBlock {
    public TankPanoramicSightBlock() {
        super(Properties.of().strength(2.5f,6f),Block.box(3.5,0,3.5,12.5,12,12.5));
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) {
        return new TankPanoramicSightBlockEntity(pos,state);
    }
}
