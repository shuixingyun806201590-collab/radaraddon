package com.yourname.radaraddon.destruction;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * BLAST-6 (user 10-28 "做3吧": batched block writes): a blast breaks its blocks without telling their neighbours one by one, and
 * tells the neighbours that are still standing once its last block is broken (DestructionJob.settle). The write itself still goes
 * through Level.setBlock (VS ship and terrain colliders, light, block-entity removal and container spill, POI, client sync and the
 * stale-cell hook all keep running); writing chunk sections directly, as FAWE does, would skip those. Interior blocks of a crater no
 * longer notify each other while it is dug, so sand, fluids and attached blocks at its edge react when the crater is finished.
 */
final class DestructionBreaker {
    /** Level.setBlock flags of a break: UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE (no neighbour updates, no neighbour shape updates). */
    static final int BREAK_FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;

    private DestructionBreaker(){}

    /** Level.destroyBlock(pos, drop) with BREAK_FLAGS instead of UPDATE_ALL: break particles and sound, drops, fluid left, game event. */
    static boolean breakBlock(Level level,BlockPos pos,boolean drop){
        BlockState state=level.getBlockState(pos);
        if(state.isAir())return false;
        var fluid=level.getFluidState(pos);
        // PL-023 §10 (review M8): a turret ring broken by the destruction service was destroyed by fire - told before it goes
        if(state.getBlock() instanceof com.yourname.radaraddon.turret.TurretRingBlock
                &&level.getBlockEntity(pos) instanceof com.yourname.radaraddon.turret.TurretRingBlockEntity ring)ring.markHit();
        if(!(state.getBlock() instanceof BaseFireBlock)
                && (!(level instanceof ServerLevel server) || !DestructionParticleBudget.exhausted(server)))
            level.levelEvent(2001,pos,Block.getId(state));
        if(drop){
            BlockEntity entity=state.hasBlockEntity()?level.getBlockEntity(pos):null;
            Block.dropResources(state,level,pos,entity,null,ItemStack.EMPTY);
        }
        boolean set=level.setBlock(pos,fluid.createLegacyBlock(),BREAK_FLAGS,512);
        if(set)level.gameEvent(GameEvent.BLOCK_DESTROY,pos,GameEvent.Context.of(null,state));
        return set;
    }

    /**
     * What setBlock's UPDATE_ALL would have done for a broken block, run once after the blast: neighbour updates for the old block,
     * then the neighbours' shapes against what is there now (Level.markAndNotifyBlock, flags 3).
     */
    static void settle(Level level,BlockPos pos,BlockState old){
        BlockState now=level.getBlockState(pos);
        level.blockUpdated(pos,old.getBlock());
        int flags=Block.UPDATE_CLIENTS;
        old.updateIndirectNeighbourShapes(level,pos,flags,511);
        now.updateNeighbourShapes(level,pos,flags,511);
        now.updateIndirectNeighbourShapes(level,pos,flags,511);
    }
}
