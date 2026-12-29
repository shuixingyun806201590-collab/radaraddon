package com.yourname.radaraddon.vessel;

import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3d;

/** 1/64 block resolution, signed normalized quaternion. Also fits full world coordinates. */
public record VesselPose(int x,int y,int z,short qx,short qy,short qz,short qw) {
    public static VesselPose of(double x,double y,double z,Quaternionfc q) {
        return new VesselPose((int)Math.round(64*x),(int)Math.round(64*y),(int)Math.round(64*z),
                quantize(q.x()),quantize(q.y()),quantize(q.z()),quantize(q.w()));
    }
    private static short quantize(float f) { return (short)Math.round(f*32767); }
    public Quaternionf rotation(Quaternionf out) { return out.set(qx,qy,qz,qw).normalize(); }
    public Vector3d position(Vector3d out) { return out.set(x/64.,y/64.,z/64.); }

    public boolean changed(VesselPose last) {
        if (last == null) return true;
        double dx=(double)x-last.x, dy=(double)y-last.y, dz=(double)z-last.z;
        if (dx*dx+dy*dy+dz*dz > 3.2*3.2) return true;
        double dot=dot(last);
        return dot*dot < .9999809615320856 * dot(this)*last.dot(last); // cos²(0.5° / 2)
    }
    public double dot(VesselPose p) { return (double)qx*p.qx+(double)qy*p.qy+(double)qz*p.qz+(double)qw*p.qw; }
}
