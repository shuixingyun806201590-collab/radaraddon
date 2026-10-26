package com.yourname.radaraddon.destruction;

import java.util.*;
import com.yourname.radaraddon.vs2.ShipRayGrid;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

/** One broadphase build per dimension/tick shared by every detonation in that tick. */
final class DestructionShipIndex {
    private long tick=Long.MIN_VALUE;
    private final ShipRayGrid grid=new ShipRayGrid();
    private List<Object> ships=List.of();
    List<Object> query(ServerLevel level,AABB area){
        if(tick!=level.getGameTime()){
            tick=level.getGameTime();
            // VS's ship world is shared by dimensions. A foreign claim must never become a blast domain here.
            ships=VsPhysics.allShips(level).stream().filter(ship->VsPhysics.isShipInDimension(level,ship)).toList();
            List<AABB> boxes=new ArrayList<>(ships.size());for(Object ship:ships)boxes.add(VsPhysics.worldBounds(ship));grid.build(boxes);
        }
        int count=grid.collect(area);List<Object> found=new ArrayList<>(count);
        // Ships without world bounds are unloaded or mid-delete; they cannot be at a blast that just happened.
        for(int i=0;i<count;i++){Object ship=ships.get(grid.shipIndex(i));AABB box=VsPhysics.worldBounds(ship);if(VsPhysics.isShipInDimension(level,ship)&&box!=null&&box.intersects(area))found.add(ship);}
        return found;
    }
}
