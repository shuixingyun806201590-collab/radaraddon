package com.yourname.radaraddon.farshell;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;

/** Centre and half extents in blocks, velocity in blocks per tick (multiply by 20 for m/s).
 * Rotation maps blueprint axes to world axes. */
public final class FarContact {
    public final long id;
    public final String kind;
    public final int faction;
    public Vec3 center, velocity;
    public final Quaternionf rotation = new Quaternionf();
    public final float hx, hy, hz;
    long tick;
    final double radius2;

    public FarContact(long id, String kind, int faction, Vec3 center, Quaternionfc rotation,
                      Vec3 velocity, float hx, float hy, float hz, long tick) {
        this.id=id; this.kind=kind; this.faction=faction;
        this.hx=hx; this.hy=hy; this.hz=hz;
        this.radius2=hx*hx+hy*hy+hz*hz;
        move(center,rotation,velocity,tick);
    }
    public void move(Vec3 center, Quaternionfc rotation, Vec3 velocity, long tick) {
        this.center=center; this.velocity=velocity; this.tick=tick;
        this.rotation.set(rotation).normalize();
    }
    public Vector3f local(Vec3 p) {
        return rotation.transformInverse(new Vector3f((float)(p.x-center.x),(float)(p.y-center.y),(float)(p.z-center.z)));
    }
    public Vec3 closest(Vec3 p){
        Vector3f v=local(p);
        v.set(Math.min(hx,Math.max(-hx,v.x)),Math.min(hy,Math.max(-hy,v.y)),Math.min(hz,Math.max(-hz,v.z)));
        rotation.transform(v);
        return center.add(v.x,v.y,v.z);
    }
    /** Slab intersection in local space. Infinity denotes a miss, 0 a start inside. */
    public double entry(Vec3 a, Vec3 b) {
        double dx=b.x-a.x,dy=b.y-a.y,dz=b.z-a.z;
        double x=a.x-center.x,y=a.y-center.y,z=a.z-center.z;
        double len=dx*dx+dy*dy+dz*dz;
        double t=len==0?0:Math.min(1,Math.max(0,-(dx*x+dy*y+dz*z)/len));
        if (square(x+dx*t)+square(y+dy*t)+square(z+dz*t)>radius2+0.001) return Double.POSITIVE_INFINITY;
        Vector3f p=local(a), d=rotation.transformInverse(new Vector3f((float)dx,(float)dy,(float)dz));
        double lo=0,hi=1;
        for(int i=0;i<3;i++){
            double h=i==0?hx:i==1?hy:hz, v=d.get(i), u=p.get(i);
            if(Math.abs(v)<1e-7) {
                if(Math.abs(u)>h+1e-5)return Double.POSITIVE_INFINITY;
                continue;
            }
            double t0=(-h-u)/v,t1=(h-u)/v;
            lo=Math.max(lo,Math.min(t0,t1)); hi=Math.min(hi,Math.max(t0,t1));
            if(lo>hi)return Double.POSITIVE_INFINITY;
        }
        return lo;
    }
    private static double square(double x){return x*x;}
}
