package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.network.VesselSnapshot;
import com.yourname.radaraddon.vessel.PoseWindow;
import com.yourname.radaraddon.vessel.VesselCells;
import com.yourname.radaraddon.vessel.VesselLights;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import org.joml.FrustumIntersection;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3d;

final class VesselModel {
    final VesselSnapshot data;
    final int unit;
    final PoseWindow pose;
    final long[] columns;
    final Vector3d center=new Vector3d();
    private final int x0,y0,z0,x1,y1,z1;
    final VertexBuffer[] buffers=new VertexBuffer[3];
    final int[] sizes=new int[3];
    final Matrix4d local=new Matrix4d();
    final Matrix4f model=new Matrix4f();
    volatile boolean closed;
    boolean baking,posed,stale;
    int current=-1, rejected,nav,waitForBytes;
    VesselLights lights;
    VesselBake ready;
    VesselModel(VesselSnapshot data,int unit,VesselModel old) {
        this.data=data;
        this.unit=unit;
        boolean hull=data.part()==0;
        var occupied=new LongOpenHashSet();
        int minX=Integer.MAX_VALUE,minY=minX,minZ=minX,maxX=Integer.MIN_VALUE,maxY=maxX,maxZ=maxX;
        for (int k:data.cells().positions()) {
            int x=VesselCells.axis(k,0),y=VesselCells.axis(k,1),z=VesselCells.axis(k,2);
            minX=Math.min(minX,x); minY=Math.min(minY,y); minZ=Math.min(minZ,z);
            maxX=Math.max(maxX,x); maxY=Math.max(maxY,y); maxZ=Math.max(maxZ,z);
            if (hull) occupied.add(ChunkPos.asLong((data.x()+x*unit)>>4,(data.z()+z*unit)>>4));
        }
        columns=occupied.toLongArray();
        // Include the full four-cell coarse mesh and both positive and negative part coordinates.
        int bias=hull?0:512;
        x0=(minX-bias-3)*unit; y0=(minY-bias-3)*unit; z0=(minZ-bias-3)*unit;
        x1=(maxX-bias+4)*unit; y1=(maxY-bias+4)*unit; z1=(maxZ-bias+4)*unit;
        center.set((x0+x1)*.5,(y0+y1)*.5,(z0+z1)*.5);
        boolean compatible=old!=null && old.unit==unit && old.data.yardSig()==data.yardSig()
                && old.data.x()==data.x() && old.data.y()==data.y() && old.data.z()==data.z();
        pose=compatible?old.pose:new PoseWindow();
        posed=compatible && old.posed;
        if (compatible && old.current>=0) {
            // Keep the last uploaded revision until its replacement is on the GPU.
            current=old.current;
            buffers[current]=old.buffers[current];
            sizes[current]=old.sizes[current];
            old.buffers[current]=null;
            stale=true;
        }
    }
    boolean yardReady(ClientLevel level) {
        var cache=level.getChunkSource();
        for (long pos:columns) {
            var chunk=cache.getChunkNow(ChunkPos.getX(pos),ChunkPos.getZ(pos));
            if (chunk==null || chunk.isEmpty() || chunk.getHighestFilledSectionIndex()<0) return false;
        }
        return columns.length>0;
    }
    boolean inView(FrustumIntersection frustum) {
        return frustum.testAab(x0,y0,z0,x1,y1,z1);
    }
    void release(int i) {
        if (buffers[i]==null) return;
        buffers[i].close();
        buffers[i]=null;
        VesselRenderer.used-=sizes[i];
        if (current==i) current=-1;
    }
    void dropPending() {
        if (ready!=null) { ready.vertices().release(); ready=null; VesselRenderer.jobs--; }
    }
    void close() {
        closed=true;
        dropPending();
        for (int i=0;i<3;i++) release(i);
    }
}
