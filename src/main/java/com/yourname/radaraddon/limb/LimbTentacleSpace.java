package com.yourname.radaraddon.limb;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Measured segments only, in a common block frame (shipyard for a VS). No Level or BE in a snapshot. */
public final class LimbTentacleSpace {
    public static final int KEEP_TICKS=3;
    public static final double BASE_CLEAR=3;
    private static final int MAX_TRACKED=1024, MAX_NEAR=96;
    private static final Map<Level,Long2ObjectOpenHashMap<LimbTentacleSpace>> ARMS=new WeakHashMap<>();
    private double[][] segments=new double[0][], near=new double[0][];
    private long ship, tick;
    private BlockPos pos;

    static void forget(Level level, BlockPos base) {
        var all=ARMS.get(level);
        if (all!=null) all.remove(base.asLong());
    }

    /** Rows are {ax,ay,az,r,bx,by,bz}. IK also uses the start of each half as a point sample. */
    double[][] neighbors(Level level,BlockPos base,long id,long now,double range,double[][] points,double[] radii) {
        var all=ARMS.computeIfAbsent(level,k->new Long2ObjectOpenHashMap<>());
        if (all.size()<MAX_TRACKED || all.containsKey(base.asLong())) all.put(base.asLong(),this);
        ship=id; tick=now; pos=base;
        if (segments.length!=2*radii.length) segments=new double[2*radii.length][7];
        for (int i=0;i<segments.length;i++) {
            double[] a=points[i/2], b=points[i/2+1], p=segments[i];
            p[3]=radii[i/2];
            for (int k=0;k<3;k++) {
                double half=(a[k]+b[k])*.5;
                p[k]=(i&1)==0 ? a[k] : half;
                p[k+4]=(i&1)==0 ? half : b[k];
            }
        }
        int n=0;
        var it=all.values().iterator();
        while (it.hasNext()) {
            var arm=it.next();
            if (now<arm.tick || now-arm.tick>KEEP_TICKS) { it.remove(); continue; }
            if (arm==this || arm.ship!=id) continue;
            double x=arm.pos.getX()-base.getX(), y=arm.pos.getY()-base.getY(), z=arm.pos.getZ()-base.getZ();
            for (double[] p:arm.segments) {
                double ax=p[0]+x, ay=p[1]+y, az=p[2]+z;
                if (ax*ax+ay*ay+az*az>range*range || close(ax,ay,az,points[0])
                        || close(p[0],p[1],p[2],arm.segments[0])) continue;
                if (n>=MAX_NEAR) break;
                if (n==near.length) near=java.util.Arrays.copyOf(near,n+8);
                if (near[n]==null) near[n]=new double[7];
                double[] o=near[n++];
                o[0]=ax; o[1]=ay; o[2]=az; o[3]=p[3]; o[4]=p[4]+x; o[5]=p[5]+y; o[6]=p[6]+z;
            }
        }
        if (n==0) return null;
        if (n!=near.length) near=java.util.Arrays.copyOf(near,n);
        return near;
    }

    private static boolean close(double x,double y,double z,double[] p) {
        x-=p[0]; y-=p[1]; z-=p[2];
        return x*x+y*y+z*z<=BASE_CLEAR*BASE_CLEAR;
    }
}
