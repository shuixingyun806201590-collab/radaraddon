package com.yourname.radaraddon.vehicle.building;

import com.yourname.radaraddon.campaign.CampaignNatural;
import com.yourname.radaraddon.campaign.CampaignScars;
import com.yourname.radaraddon.vehicle.wheel.TrackCrushLevel;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import static com.yourname.radaraddon.vehicle.building.StructureScan.*;

/** Loaded columns only. The scan is speculative, the commit checks every position again. */
final class StructureLevel implements StructureSite {
    private static final Direction[] SIDES=Direction.values();
    private static final int FLAGS=Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final ServerLevel level;
    private final TrackCrushLevel rules;
    private int columnX=Integer.MIN_VALUE, columnZ;
    private boolean shipyard;

    // The shipyard reservation is per chunk. Never retain the chunk or any shape across ticks.
    private boolean shipyard(BlockPos p) {
        int cx=p.getX()>>4, cz=p.getZ()>>4;
        if (columnX!=cx || columnZ!=cz) {
            columnX=cx;
            columnZ=cz;
            shipyard=VsPhysics.isShipyardBlock(level,p);
        }
        return shipyard;
    }
    private final BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();

    StructureLevel(ServerLevel level) {
        this.level=level;
        this.rules=new TrackCrushLevel(level);
    }

    @Override public int cell(int x,int y,int z) {
        if (y>=level.getMaxBuildHeight()) return AIR;
        if (y<level.getMinBuildHeight()) return UNKNOWN;
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if (chunk==null) return UNKNOWN;
        var pos=cursor.set(x,y,z);
        var state=chunk.getBlockState(pos);
        if (state.isAir() || !state.getFluidState().isEmpty()) return AIR;
        if (shipyard(pos)) return UNKNOWN;
        if (state.hasBlockEntity()) return EXCLUDED;
        if (TrackCrushLevel.terrain(state) || CampaignNatural.groundOrDeposit(state) || state.getDestroySpeed(chunk,pos)<0)
            return state.getCollisionShape(chunk,pos).isEmpty()?AIR:SOLID;
        if (!rules.structure(pos,state)) return EXCLUDED;
        return state.isCollisionShapeFullBlock(chunk,pos)?WALL:PART;
    }

    @Override public boolean detach(StructureCluster cluster,long impact) {
        long[] keys=cluster.blocks();
        int n=keys.length;
        BlockPos[] positions=new BlockPos[n];
        BlockState[] states=new BlockState[n];
        boolean[] surface=new boolean[n];
        var mine=new HashSet<Long>();
        for (long k:keys) mine.add(k);
        for (int i=0;i<n;i++) {
            BlockPos p=positions[i]=BlockPos.of(keys[i]);
            var chunk=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
            if (chunk==null || !level.getWorldBorder().isWithinBounds(p) || shipyard(p)) return false;
            states[i]=chunk.getBlockState(p);
            if (!rules.structure(p,states[i])) return false;
            for (Direction d:SIDES) {
                BlockPos near=p.relative(d);
                if (!rules.loaded(near.getX(),near.getY(),near.getZ())) return false;
                if (!mine.contains(near.asLong())) surface[i]=true;
            }
        }
        // Refuse a detached snapshot if the world rejects its spawn.
        if (n>=MIN_BLOCKS && !level.addFreshEntity(FallingStructureEntity.create(level,cluster,states,BlockPos.of(impact)))) return false;
        for (int i=0;i<n;i++) {
            CampaignScars.noteBreak(level,positions[i],states[i]);
            level.setBlock(positions[i],Blocks.AIR.defaultBlockState(),FLAGS);
        }
        var sweep=new HashSet<Long>();
        for (int i=0;i<n;i++) {
            if (!surface[i]) continue;
            BlockPos p=positions[i];
            level.updateNeighborsAt(p,states[i].getBlock());
            level.getBlockState(p).updateNeighbourShapes(level,p,Block.UPDATE_ALL);
            if (n<MIN_BLOCKS)
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,states[i]),
                        p.getX()+.5,p.getY()+.5,p.getZ()+.5,7,.2,.25,.2,.09);
            for (Direction d:SIDES) {
                BlockPos near=p.relative(d);
                if (!mine.contains(near.asLong()) && sweep.add(near.asLong())) {
                    var nearState=level.getBlockState(near);
                    if (rules.looseAttachment(near,nearState)) {
                        CampaignScars.noteBreak(level,near,nearState);
                        level.destroyBlock(near,false);
                    }
                }
            }
        }
        return true;
    }
}
