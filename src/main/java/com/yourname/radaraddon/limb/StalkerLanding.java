package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.CoreGround;
import java.util.function.Predicate;

/** A candidate for the deployed S50 (18 by 11 hull). The ordinate is the floor, not its centre of mass. */
record StalkerLanding(double x, double y, double z) {
    static final int RADIUS = 12;

    /** Try the near side first, then either flank. Never use an unverified target's own square. */
    static StalkerLanding find(CoreGround g, double[] pads, int count, double fromX, double fromZ,
                               double tx, double ty, double tz, double reach, Predicate<StalkerLanding> vacant) {
        if (count<3 || !Double.isFinite(fromX+fromZ+tx+ty+tz+reach) || reach<=0) return null;
        double start = Math.atan2(fromZ-tz, fromX-tx);
        for (int i=0; i<24; i++) {
            double angle = start + (i%8) * (Math.PI*.25);
            double r = i<8 ? 9 : i<16 ? 6.5 : 11.5;
            double px = tx + r*Math.cos(angle), pz = tz + r*Math.sin(angle);
            if (Math.hypot(px-fromX,pz-fromZ)>reach) continue;
            double py = g.top(cell(px),cell(pz));
            if (!Double.isFinite(py) || Math.abs(py-ty)>6) continue;
            var spot = new StalkerLanding(px,py,pz);
            if (spot.clear(g,pads,count) && vacant.test(spot)) return spot;
        }
        return null;
    }

    /** After a blocked final approach, find a reachable emergency pad under or beside the hull. */
    static StalkerLanding divert(CoreGround g,double[] pads,int count,double sx,double sy,double sz,
                                 double reach,Predicate<StalkerLanding> vacant) {
        if (count<3 || !Double.isFinite(sx+sy+sz+reach)) return null;
        for (int i=0;i<=16;i++) {
            double r=i==0 ? 0 : Math.min(reach,i<=8 ? 3 : 8);
            if (i>8 && reach<=3) break;
            double angle=(i%8)*(Math.PI*.25);
            double px=sx+r*Math.cos(angle), pz=sz+r*Math.sin(angle);
            double floor=g.top(cell(px),cell(pz));
            if (!Double.isFinite(floor) || floor>sy+1) continue;
            var candidate=new StalkerLanding(px,floor,pz);
            if (candidate.clear(g,pads,count) && vacant.test(candidate)) return candidate;
        }
        return null;
    }

    boolean clear(CoreGround g, double[] pads, int count) {
        if (count<3 || !Double.isFinite(x+y+z)) return false;
        for (int i=0; i<count; i++) {
            int px = cell(x+pads[i*2]), pz = cell(z+pads[i*2+1]);
            double top = g.top(px,pz);
            if (!Double.isFinite(top) || Math.abs(top-y)>1 || !g.solid(px,cell(top-.05),pz)) return false;
        }
        // Heightmap columns look down from open sky. A tunnel or a gap under a slab cannot pass.
        for (int dz=-RADIUS; dz<=RADIUS; dz++) for (int dx=-RADIUS; dx<=RADIUS; dx++) {
            if (dx*dx + dz*dz > RADIUS*RADIUS) continue;
            double h = g.top(cell(x)+dx, cell(z)+dz);
            if (!Double.isFinite(h) || h>y+2 || h<y-2) return false;
        }
        return true;
    }

    /** Conservative top clearance for an upright hull, including its nose before takeoff and tail at descent. */
    boolean corridor(CoreGround g, double sx, double floor, double sz, double height) {
        double dx=x-sx, dz=z-sz, distance=Math.hypot(dx,dz);
        if (!Double.isFinite(distance+height+floor) || distance>140) return false;
        double ux = distance<.01 ? 1 : dx/distance, uz = distance<.01 ? 0 : dz/distance;
        // Visit the column grid directly. Sampling at unit steps along a diagonal can miss a one-cell pole.
        double r=RADIUS+.71;
        int left=cell(Math.min(sx,x)-r), right=cell(Math.max(sx,x)+r);
        int back=cell(Math.min(sz,z)-r), front=cell(Math.max(sz,z)+r);
        for (int pz=back;pz<=front;pz++) for (int px=left;px<=right;px++) {
            double u=px+.5-sx, v=pz+.5-sz;
            double d=ux*u+uz*v, across=ux*v-uz*u;
            double outside=Math.max(-d,Math.max(0,d-distance));
            if (outside*outside+across*across>r*r) continue;
            double room=clearance(d,r,distance,floor,height);
            double top=g.top(px,pz);
            if (!Double.isFinite(top) || top>room) return false;
        }
        return true;
    }

    double clearance(double d,double r,double distance,double floor,double height) {
        double start=Math.max(0,d-r)/Math.max(1,distance);
        double end=Math.max(0,distance-d-r)/Math.max(1,distance);
        return Math.min(floor+height*Math.min(1,6*start*start),y+height*Math.min(1,2.2*end))+3;
    }

    private static int cell(double d) { return (int)Math.floor(d); }
}
