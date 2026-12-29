package com.yourname.radaraddon.dhground.client;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import org.joml.Matrix4d;
import org.joml.Vector3d;

/** One hysteresis state per hull. Choose navigation points across moving parts in hull space. */
final class VesselView {
    final Int2ObjectLinkedOpenHashMap<VesselModel> parts=new Int2ObjectLinkedOpenHashMap<>();
    final Matrix4d frame=new Matrix4d();
    final Vector3d point=new Vector3d();
    final VesselModel[] selected=new VesselModel[3];
    final double[] scores=new double[3];
    boolean active, visible;
    float fade,speed;
    long time,lastLeaseMs;

    void selectLights() {
        boolean colored=false;
        java.util.Arrays.fill(scores,Double.NEGATIVE_INFINITY);
        java.util.Arrays.fill(selected,null);
        for (var p:parts.values()) {
            p.nav=0;
            if (p.current<0 || p.lights==null) continue;
            colored|=p.lights.colored();
            int bias=p.data.part()==0?0:512;
            for (int j=0;j<3;j++) {
                var c=p.lights.candidates()[j];
                p.local.transformPosition((c.x()-bias)*p.unit,(c.y()-bias)*p.unit,(c.z()-bias)*p.unit,point);
                double score=(j==0?-point.x:j==1?point.x:point.z)+point.y*.0001;
                if (score>scores[j]) { scores[j]=score; selected[j]=p; }
            }
        }
        if (!colored) for (int j=0;j<3;j++) if (selected[j]!=null) selected[j].nav|=1<<j;
    }
}
