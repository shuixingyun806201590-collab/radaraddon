package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.network.VesselSnapshot;
import com.yourname.radaraddon.vessel.PoseWindow;
import com.yourname.radaraddon.vessel.VesselLights;
import org.joml.Matrix4d;
import org.joml.Matrix4f;

final class VesselModel {
    final VesselSnapshot data;
    final int unit;
    final PoseWindow pose=new PoseWindow();
    final VertexBuffer[] buffers=new VertexBuffer[3];
    final int[] sizes=new int[3];
    final Matrix4d local=new Matrix4d();
    final Matrix4f model=new Matrix4f();
    volatile boolean closed;
    boolean baking,posed;
    int current=-1, rejected,nav;
    VesselLights lights;
    VesselBake ready;
    VesselModel(VesselSnapshot data,int unit) { this.data=data; this.unit=unit; }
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
