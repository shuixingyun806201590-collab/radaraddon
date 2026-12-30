package com.yourname.radaraddon.dhground.client;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import org.joml.Matrix4d;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/** One hysteresis state per hull. All parts share the root lighting classification. */
final class VesselView {
    final Int2ObjectLinkedOpenHashMap<VesselModel> parts=new Int2ObjectLinkedOpenHashMap<>();
    final Matrix4d frame=new Matrix4d();
    final Vector3d point=new Vector3d();
    final Vector3d target=new Vector3d(),scale=new Vector3d(1),velocity=new Vector3d();
    final Quaternionf orientation=new Quaternionf();
    private final Vector3d anchor=new Vector3d(),offset=new Vector3d();
    private final Quaternionf rotation=new Quaternionf(),turn=new Quaternionf();
    int lights,signal;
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
        // Authored red/green lamps replace only the synthesized position pair.
        boolean colored=false;
        for(var p:parts.values())
            if(p.current>=0 && p.lights!=null && (p.data.part()==0 || p.posed))colored|=p.lights.colored();
        signal=lights | (colored?64:0);
    }
}
