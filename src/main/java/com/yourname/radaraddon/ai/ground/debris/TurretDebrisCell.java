package com.yourname.radaraddon.ai.ground.debris;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/** A render-only cell. No inventory, capability, actor or block entity is carried on the server. */
public record TurretDebrisCell(BlockPos pos, BlockState state, CompoundTag visual) {
    public TurretDebrisCell {
        pos = pos.immutable();
        visual = TurretDebrisSnapshot.visualOnly(visual);
    }
}
