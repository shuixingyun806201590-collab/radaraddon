package com.yourname.radaraddon.server;

import com.yourname.radaraddon.network.ShipLodOccupancyPacket;
import com.yourname.radaraddon.vessel.VesselCells;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import org.valkyrienskies.core.api.ships.Ship;

/** State for a single loaded ship. Unchanged parts keep both their anchor and their last sent rotation. */
final class ShipLodOccupancySnap {
    final ServerLevel world;
    Ship ship;
    final ArrayList<VesselPart> parts=new ArrayList<>();
    int seen, sampled, retry;
    boolean loaded;
    private VesselRecognition equipment;
    private long probeAt;
    void lights() {
        if(equipment==null || parts.isEmpty() || !loaded || world.getGameTime()<probeAt)return;
        probeAt=world.getGameTime()+10;
        var root=parts.get(0);
        int flags=equipment.classify(world,ship);
        if (root.lights!=flags) {
            root.lights=flags;
            root.refresh=true;
        }
    }
    double priority;
    ShipLodOccupancyPacket legacy;

    ShipLodOccupancySnap(ServerLevel level,Ship ship) {
        this.world=level;
        this.ship=ship;
    }
    void bind(Ship current,boolean live) {
        if(ship!=current || loaded!=live) {
            for(var part:parts)part.entity=null;
            if(live)sampled=retry=0;
            ship=current;
            loaded=live;
        }
    }
    void commit(VesselCapture capture) {
        for (int i=0;i<capture.result.size();i++) {
            var fresh=capture.result.get(i);
            for (var old:parts) {
                if (old.data.part()==fresh.data.part() && old.data.yardSig()==fresh.data.yardSig()
                        && old.data.revision()==fresh.data.revision()) {
                    old.entity=fresh.entity;
                    capture.result.set(i,old);
                    break;
                }
            }
        }
        if (parts.isEmpty() || parts.get(0)!=capture.result.get(0)) legacy=null;
        equipment=capture.equipment;
        probeAt=0;
        parts.clear();
        parts.addAll(capture.result);
    }

    // Old peers only. Preserve the historical bit order and 24k-cell limit.
    ShipLodOccupancyPacket legacy() {
        if (legacy!=null) return legacy;
        var data=parts.get(0).data;
        var cells=data.cells();
        int mx=0,my=0,mz=0;
        for (int k:cells.positions()) {
            mx=Math.max(mx,VesselCells.axis(k,0));
            my=Math.max(my,VesselCells.axis(k,1));
            mz=Math.max(mz,VesselCells.axis(k,2));
        }
        int step=0,nx,ny,nz;
        do { step++; nx=mx/step+1; ny=my/step+1; nz=mz/step+1; } while ((long)nx*ny*nz>24000);
        BitSet solid=new BitSet(),detail=new BitSet();
        int[] colors=new int[nx*ny*nz];
        for (int i=0;i<cells.positions().length;i++) {
            int k=cells.positions()[i],m=cells.materials()[i];
            int j=(VesselCells.axis(k,0)/step*ny+VesselCells.axis(k,1)/step)*nz+VesselCells.axis(k,2)/step;
            if (!detail.get(j)) colors[j]=m&VesselCells.MASK;
            solid.set(j);
            if ((m&VesselCells.DETAIL)!=0) detail.set(j);
        }
        int[] rgb=solid.stream().map(i->colors[i]).toArray();
        return legacy=new ShipLodOccupancyPacket(data.ship(),data.x(),data.y(),data.z(),step,nx,ny,nz,
                data.yardSig(),solid.toByteArray(),detail.toByteArray(),rgb,rgb.length,detail.cardinality());
    }
}
