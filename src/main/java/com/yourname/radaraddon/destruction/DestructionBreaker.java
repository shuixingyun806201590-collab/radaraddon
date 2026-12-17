package com.yourname.radaraddon.destruction;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.redstone.NeighborUpdater;
import net.minecraftforge.event.ForgeEventFactory;
import java.util.EnumSet;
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

    // BlockBehaviour.UPDATE_SHAPE_ORDER differs from NeighborUpdater.UPDATE_ORDER.
    private static final Direction[] SHAPE_ORDER={Direction.WEST,Direction.EAST,Direction.NORTH,Direction.SOUTH,Direction.DOWN,Direction.UP};

    static Direction border(int coordinate,Direction low,Direction high){
        int local=coordinate&15;
        return local==0?low:local==15?high:null;
    }

    private static boolean missing(ServerLevel level,BlockPos p,Direction d){
        return level.getChunkSource().getChunkNow((p.getX()+d.getStepX())>>4,(p.getZ()+d.getStepZ())>>4)==null;
    }

    /** Only for a crater touching a missing column. A single call to blockUpdated
     * would fan out to all six directions and synchronously generate the missing side. */
    private static void settleBoundary(ServerLevel level,BlockPos pos,BlockState old,Direction dx,Direction dz){
        BlockState now=level.getBlockState(pos);
        if(!level.isDebug()){
            EnumSet<Direction> sides=EnumSet.allOf(Direction.class);
            if(dx!=null)sides.remove(dx);
            if(dz!=null)sides.remove(dz);
            if(!ForgeEventFactory.onNeighborNotify(level,pos,now,sides,false).isCanceled()){
                for(Direction side:NeighborUpdater.UPDATE_ORDER){
                    if(side!=dx&&side!=dz)level.neighborChanged(pos.relative(side),old.getBlock(),pos);
                }
            }
        }
        int flags=Block.UPDATE_CLIENTS;
        old.updateIndirectNeighbourShapes(level,pos,flags,511);
        for(Direction side:SHAPE_ORDER){
            if(side!=dx&&side!=dz)level.neighborShapeChanged(side.getOpposite(),now,pos.relative(side),pos,flags,511);
        }
        now.updateIndirectNeighbourShapes(level,pos,flags,511);
    }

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
        if(level instanceof ServerLevel server){
            int x=pos.getX(),z=pos.getZ();
            // The edge snapshot can outlive the source chunk by several ticks.
            if(server.getChunkSource().getChunkNow(x>>4,z>>4)==null)return;
            Direction dx=border(x,Direction.WEST,Direction.EAST);
            Direction dz=border(z,Direction.NORTH,Direction.SOUTH);
            if(dx!=null&&!missing(server,pos,dx))dx=null;
            if(dz!=null&&!missing(server,pos,dz))dz=null;
            if(dx!=null||dz!=null){
                settleBoundary(server,pos,old,dx,dz);
                return;
            }
        }
        BlockState now=level.getBlockState(pos);
        level.blockUpdated(pos,old.getBlock());
        int flags=Block.UPDATE_CLIENTS;
        old.updateIndirectNeighbourShapes(level,pos,flags,511);
        now.updateNeighbourShapes(level,pos,flags,511);
        now.updateIndirectNeighbourShapes(level,pos,flags,511);
    }
}
