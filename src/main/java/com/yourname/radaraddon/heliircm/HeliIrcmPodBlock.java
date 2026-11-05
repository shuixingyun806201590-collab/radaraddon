package com.yourname.radaraddon.heliircm;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The head variant has a render-only block entity; no ticker or interaction behavior. */
public final class HeliIrcmPodBlock extends HeliIrcmMountBlock implements EntityBlock {
    public HeliIrcmPodBlock(Properties properties) { super(properties); }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.ENTITYBLOCK_ANIMATED; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HeliIrcmPodBlockEntity(pos, state);
    }
}
