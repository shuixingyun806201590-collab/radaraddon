package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * FX-02 (Astra B2): runtime rounds can wait several ticks between the contact and the terminal commit (event chunks
 * not ready). The hit face must be taken in the ship frame OF THE CONTACT TICK: recomputing it at commit with the
 * moved ship's new transform gives a wrong face or none. So the runtime freezes the snapshot when contact is
 * confirmed (and re-freezes the whole group when it re-confirms) and only releases it at commit.
 * The frozen hit/face/blockPos are in the hit block's own frame (shipyard for a ship), so they stay correct while
 * the ship moves; the centre goes to world later through the ship's transform at commit, i.e. where that hull
 * point is when the event fires.
 */
public final class RuntimeImpactFreeze {
    private RuntimeImpactFreeze(){}

    /** Snapshot of the contact tick; velocity in blocks/tick. A null or MISS hit keeps only the velocity. */
    public static ImpactSnapshot freeze(ServerLevel level,Vec3 velocity,Vec3 from,Vec3 to,WorldShipRayHit hit,long tick){
        BlockPos pos=hit==null||hit.miss()?null:hit.blockPos();
        ImpactFace face=pos==null?null:faceOf(level,pos,from,to);
        return new ImpactSnapshot(velocity,face==null?null:face.point(),face==null?null:face.face(),pos,tick,tick,hit==null||hit.miss()?null:hit.location());
    }

    /**
     * What the commit hands to the destruction entry, stamped {@code now} for the store's own TTL while
     * {@code collidedAt} keeps the contact tick. No frozen snapshot (an impact restored from a save, or no contact
     * recorded): the current velocity only. A wait longer than {@code maxWait} ticks (a held fuse, not an event
     * wait): the frozen velocity only, the face is dropped rather than applied to a hull that may have changed.
     */
    public static ImpactSnapshot release(ImpactSnapshot frozen,Vec3 currentVelocity,long now,long maxWait){
        if(frozen==null)return new ImpactSnapshot(currentVelocity,null,null,null,now,now);
        if(now-frozen.collidedAt()>maxWait)return new ImpactSnapshot(frozen.velocity(),null,null,null,now,frozen.collidedAt());
        return new ImpactSnapshot(frozen.velocity(),frozen.hit(),frozen.face(),frozen.blockPos(),now,frozen.collidedAt(),frozen.contactWorld());
    }

    /** Entry face of the world segment into {@code pos}, computed in {@code pos}'s frame with the transform of NOW. */
    public static ImpactFace faceOf(ServerLevel level,BlockPos pos,Vec3 from,Vec3 to){
        if(pos==null||from==null||to==null)return null;
        Object ship=VsPhysics.shipAt(level,pos);
        if(ship!=null){
            from=VsPhysics.pointToLocal(ship,from,false);
            to=VsPhysics.pointToLocal(ship,to,false);
        }
        return ImpactGeometry.segmentEntry(from,to,pos.getX(),pos.getY(),pos.getZ());
    }
}
