package com.yourname.radaraddon.world;

import java.util.function.IntBinaryOperator;

/** Bounded column sweep for the native, ticketless flight path. Heights remain approximate.
 * MIN_VALUE means not available yet, MAX_VALUE means the vanilla loaded-column path owns it.
 * No allocation per query. Unknown columns do not become solid or stop flight. */
public final class ChunkFreeGroundSweep {
    public boolean missing;
    public double hitX, hitY, hitZ, hitFraction;

    public boolean sweep(double x, double y, double z, double ex, double ey, double ez,
                         IntBinaryOperator heights) {
        return sweep(x,y,z,ex,ey,ez,heights,1);
    }

    /** Only unresolved columns before a confirmed exact hit may delay that hit. */
    public boolean sweep(double x, double y, double z, double ex, double ey, double ez,
                         IntBinaryOperator heights, double limit) {
        missing = false;
        if (!Double.isFinite(x+y+z+ex+ey+ez) || !Double.isFinite(limit)) return false;
        limit=Math.max(0,Math.min(1,limit));
        double dx=ex-x, dy=ey-y, dz=ez-z;
        int cx=(int)Math.floor(x/16), cz=(int)Math.floor(z/16);
        int sx=Double.compare(dx,0), sz=Double.compare(dz,0);
        double tx=sx==0?Double.POSITIVE_INFINITY:((cx+(sx>0?1:0))*16.0-x)/dx;
        double tz=sz==0?Double.POSITIVE_INFINITY:((cz+(sz>0?1:0))*16.0-z)/dz;
        double dtx=sx==0?Double.POSITIVE_INFINITY:16/Math.abs(dx);
        double dtz=sz==0?Double.POSITIVE_INFINITY:16/Math.abs(dz);
        double enter=0;
        for(int n=0;n<256;n++) {
            double exit=Math.min(limit,Math.min(tx,tz));
            if(contact(x,y,z,dx,dy,dz,enter,exit,heights.applyAsInt(cx,cz))) return true;
            if(exit>=limit) return false;
            boolean crossX=tx<=tz, crossZ=tz<=tx;
            if(crossX && crossZ && sx!=0 && sz!=0) {
                if(contact(x,y,z,dx,dy,dz,exit,exit,heights.applyAsInt(cx+sx,cz))) return true;
                if(contact(x,y,z,dx,dy,dz,exit,exit,heights.applyAsInt(cx,cz+sz))) return true;
            }
            if(crossX){cx+=sx;tx+=dtx;}
            if(crossZ){cz+=sz;tz+=dtz;}
            enter=exit;
        }
        missing=true;
        return false;
    }

    private boolean contact(double x,double y,double z,double dx,double dy,double dz,
                            double enter,double exit,int height) {
        if(height==Integer.MIN_VALUE){missing=true;return false;}
        if(height==Integer.MAX_VALUE || Math.min(y+dy*enter,y+dy*exit)>height) return false;
        double t=dy<0?Math.max(enter,Math.min(exit,(height-y)/dy)):enter;
        hitX=x+dx*t;hitY=height;hitZ=z+dz*t;hitFraction=t;
        return true;
    }
}
