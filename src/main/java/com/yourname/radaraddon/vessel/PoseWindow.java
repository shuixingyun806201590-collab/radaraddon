package com.yourname.radaraddon.vessel;

import org.joml.Quaternionf;
import org.joml.Vector3d;

public final class PoseWindow {
    public final Vector3d position=new Vector3d();
    public final Quaternionf rotation=new Quaternionf();
    private final Vector3d from=new Vector3d(), to=new Vector3d();
    private final Quaternionf first=new Quaternionf(), last=new Quaternionf();
    private long start;
    private double window;
    public double speed;

    public void accept(VesselPose pose,long now) {
        if (start != 0) {
            sample(now);
            from.set(position);
            first.set(rotation);
        }
        pose.position(to);
        pose.rotation(last);
        if (start == 0 || from.distanceSquared(to)>4096) {
            from.set(to);
            first.set(last);
        }
        window=Math.max(50_000_000,Math.min(150_000_000,now-start));
        speed=from.distance(to)*1e9/window;
        start=now;
        sample(now);
    }
    public void sample(long now) {
        if (start == 0) return;
        double t=Math.max(0,Math.min(1,(now-start)/window));
        from.lerp(to,t,position);
        first.slerp(last,(float)t,rotation);
        if (now-start > 350_000_000) speed=0;
    }
}
