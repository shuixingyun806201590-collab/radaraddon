package com.yourname.radaraddon.munitions.heavy;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Carries the rack's Forge data (RackTune pitch, wrench nudge, PGM target) and lets the bomb mesh render. */
public class HeavyBombRackBlockEntity extends BlockEntity {
    public HeavyBombRackBlockEntity(BlockPos pos, BlockState state) {
        super(HeavyBombRegistry.RACK_BE.get(), pos, state);
    }

    public HeavyBombType type() {
        return getBlockState().getBlock() instanceof HeavyBombRackBlock b ? b.type : HeavyBombType.FAB3000;
    }

    /** The bomb hangs up to half its length past the rack and below it. */
    @Override
    public AABB getRenderBoundingBox() {
        double r = type().lengthM / 2 + 1.5;
        return new AABB(worldPosition).inflate(r);
    }
}
