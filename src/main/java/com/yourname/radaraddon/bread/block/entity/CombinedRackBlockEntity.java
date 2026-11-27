package com.yourname.radaraddon.bread.block.entity;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public final class CombinedRackBlockEntity extends RackBlockEntity {
    public CombinedRackBlockEntity(BlockPos pos, BlockState state) {
        super(MianbaosModernwarfareModBlockEntities.COMBINED_RACK.get(), pos, state);
    }

    @Override public AABB getRenderBoundingBox() { return new AABB(worldPosition).inflate(2); }
}
