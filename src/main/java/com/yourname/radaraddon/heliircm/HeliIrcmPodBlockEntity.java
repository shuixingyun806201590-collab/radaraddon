package com.yourname.radaraddon.heliircm;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Appearance only: no custom saved fields, ticking, capability, or packet. */
public final class HeliIrcmPodBlockEntity extends BlockEntity {
    public HeliIrcmPodBlockEntity(BlockPos pos, BlockState state) {
        super(HeliIrcmRegistry.POD_BE.get(), pos, state);
    }
}
