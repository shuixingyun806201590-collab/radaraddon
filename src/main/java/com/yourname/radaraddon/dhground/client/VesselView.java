package com.yourname.radaraddon.dhground.client;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import org.joml.Matrix4d;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/** One hysteresis state per hull. Choose navigation points across moving parts in hull space. */
final class VesselView {
    final Int2ObjectLinkedOpenHashMap<VesselModel> parts=new Int2ObjectLinkedOpenHashMap<>();
    final Matrix4d frame=new Matrix4d();
    final Vector3d point=new Vector3d();
    final Vector3d target=new Vector3d(),scale=new Vector3d(1),velocity=new Vector3d();
    final Quaternionf orientation=new Quaternionf();
    private final Vector3d anchor=new Vector3d(),offset=new Vector3d();
    private final Quaternionf rotation=new Quaternionf(),turn=new Quaternionf();
    final VesselModel[] selected=new VesselModel[3];
    final double[] scores=new double[3];
    boolean active,visible;
    float speed;
    long lastLeaseMs;
    private boolean local;
    private long sampled,transition;

    // Both sources refer to the yard minimum. Decay the source offset, not the ship's motion.
    void locate(boolean live,long now) {
        if (sampled!=0 && local!=live) {
            double dt=Math.max(0,Math.min(.05,(now-sampled)*1e-9));
            offset.set(anchor).fma(dt,velocity).sub(target);
            turn.set(orientation).conjugate().premul(rotation).normalize();
            transition=offset.lengthSquared()<64*64 ? now : 0;
        }
        sampled=now;
        local=live;
        anchor.set(target);
        rotation.set(orientation);
        if (transition==0) return;
        double t=(now-transition)/150_000_000.;
        if (t>=1 || t<0) { transition=0; return; }
        double residual=1-t*t*(3-2*t);
        anchor.fma(residual,offset);
        rotation.identity().slerp(turn,(float)residual).mul(orientation).normalize();
    }

    double relative(double x,double y,double z,Vector3d center) {
        frame.translation(anchor.x-x,anchor.y-y,anchor.z-z).rotate(rotation).scale(scale);
        return frame.transformPosition(center,point).length();
    }

    void selectLights() {
        boolean colored=false;
        java.util.Arrays.fill(scores,Double.NEGATIVE_INFINITY);
        java.util.Arrays.fill(selected,null);
        for (var p:parts.values()) {
            p.nav=0;
            if (p.current<0 || p.lights==null || p.data.part()!=0 && !p.posed) continue;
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
