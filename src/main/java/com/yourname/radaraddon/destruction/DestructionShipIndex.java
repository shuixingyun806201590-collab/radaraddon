package com.yourname.radaraddon.destruction;

import java.util.*;
import com.yourname.radaraddon.vs2.ShipRayGrid;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One broadphase build per dimension/tick shared by every detonation in that tick. */
final class DestructionShipIndex {
    private long tick=Long.MIN_VALUE;
    private final ShipRayGrid grid=new ShipRayGrid();
    private List<Object> ships=List.of();
    private List<AABB> boxes=List.of();
    private List<Object> unknown=List.of();
    List<Object> query(ServerLevel level,AABB area){
        if(tick!=level.getGameTime()){
            tick=level.getGameTime();ships=List.copyOf(VsPhysics.allShips(level));
            boxes=new ArrayList<>(ships.size());unknown=new ArrayList<>();for(Object ship:ships){AABB box=bounds(ship);boxes.add(box);if(box==null)unknown.add(ship);}grid.build(boxes);
        }
        int count=grid.collect(area);List<Object> found=new ArrayList<>(count);
        // Only ships with neither a world box nor a usable transform; resolveDomains times them out.
        found.addAll(unknown);
        for(int i=0;i<count;i++){int index=grid.shipIndex(i);Object ship=ships.get(index);AABB box=VsPhysics.worldBounds(ship);if(box==null)box=boxes.get(index);if(box!=null&&box.intersects(area))found.add(ship);}
        return found;
    }

    /** VS world AABB, else the shipyard box carried through the sim transform. VS drops its world AABB
     * when it straddles shipyard/world or is non-finite, while the transform may still be valid. */
    static AABB bounds(Object ship){
        AABB box=VsPhysics.worldBounds(ship);if(box!=null)return box;
        AABB local=VsPhysics.localBounds(ship);if(local==null)return null;
        double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX,maxX=Double.NEGATIVE_INFINITY,maxY=maxX,maxZ=maxX;
        for(int i=0;i<8;i++){
            Vec3 p=VsPhysics.pointToWorld(ship,new Vec3((i&1)==0?local.minX:local.maxX,(i&2)==0?local.minY:local.maxY,(i&4)==0?local.minZ:local.maxZ),false);
            if(p==null||!Double.isFinite(p.x)||!Double.isFinite(p.y)||!Double.isFinite(p.z))return null;
            minX=Math.min(minX,p.x);minY=Math.min(minY,p.y);minZ=Math.min(minZ,p.z);maxX=Math.max(maxX,p.x);maxY=Math.max(maxY,p.y);maxZ=Math.max(maxZ,p.z);
        }
        return new AABB(minX,minY,minZ,maxX,maxY,maxZ);
    }
}
