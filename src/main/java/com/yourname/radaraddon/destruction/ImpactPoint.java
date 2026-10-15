package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Many bread procedures hand over the struck block's integer position: its minimum corner, which for a deck hit
 * is the underside of the deck block (one block below the surface). The blast then started inside the hull, the
 * hold took the lower hemisphere, and the deck cells touching the corner were under-dosed, so decks stayed while
 * interiors broke and small warheads could not crack the block they hit. Use the face the munition came through.
 */
public final class ImpactPoint {
    private ImpactPoint(){}
    /** Level glue: only integer block corners from a live munition near the block are moved. */
    static Vec3 refine(ServerLevel level,Entity source,Vec3 center){
        if(source==null||center==null||!VsPhysics.isLiveLevel(level))return center;
        if(center.x!=Math.floor(center.x)||center.y!=Math.floor(center.y)||center.z!=Math.floor(center.z))return center;
        BlockPos pos=BlockPos.containing(center);
        if(level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null||level.getBlockState(pos).isAir())return center;
        Vec3 from=source.position();
        Object ship=VsPhysics.shipAt(level,pos);
        if(ship!=null){from=VsPhysics.pointToLocal(ship,from,false);if(from==null)return center;}
        if(from.distanceToSqr(Vec3.atCenterOf(pos))>32*32)return center;
        return ImpactGeometry.entry(from,pos.getX(),pos.getY(),pos.getZ());
    }
}
