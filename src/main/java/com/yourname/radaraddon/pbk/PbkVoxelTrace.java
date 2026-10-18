package com.yourname.radaraddon.pbk;

/** Integer-cell DDA: avoids epsilon-position loops at VS shipyard magnitudes. */
public final class PbkVoxelTrace {
    private PbkVoxelTrace(){}
    public static int count(double ax,double ay,double az,double bx,double by,double bz,PbkVoxelReader read){
        if(!Double.isFinite(ax+ay+az+bx+by+bz))return 3;
        double dx=bx-ax,dy=by-ay,dz=bz-az;
        int x=(int)Math.floor(ax),y=(int)Math.floor(ay),z=(int)Math.floor(az);
        int sx=Double.compare(dx,0),sy=Double.compare(dy,0),sz=Double.compare(dz,0);
        double tx=first(ax,dx,x,sx),ty=first(ay,dy,y,sy),tz=first(az,dz,z,sz);
        double ix=dx==0?Double.POSITIVE_INFINITY:Math.abs(1/dx),iy=dy==0?Double.POSITIVE_INFINITY:Math.abs(1/dy),iz=dz==0?Double.POSITIVE_INFINITY:Math.abs(1/dz);
        int total=0;double t=0;
        for(int step=0;step<8192;step++){
            double next=Math.min(1,Math.min(tx,Math.min(ty,tz)));
            if(next>t+1e-12){total+=Math.max(0,read.resistance(x,y,z));if(total>=3)return 3;}
            if(next>=1)return total;
            boolean cx=tx<=next+1e-12,cy=ty<=next+1e-12,cz=tz<=next+1e-12;
            if(cx){x+=sx;tx+=ix;}if(cy){y+=sy;ty+=iy;}if(cz){z+=sz;tz+=iz;}
            t=next;
        }
        return 3; // Unknown geometry is never treated as open air.
    }
    private static double first(double a,double d,int c,int sign){return sign==0?Double.POSITIVE_INFINITY:((sign>0?c+1.0:c)-a)/d;}
    /** Inclusive slab clipping; returns null when the segment misses. */
    public static double[] interval(double[] a,double[] b,double[] lo,double[] hi){
        double enter=0,exit=1;
        for(int i=0;i<3;i++){
            double d=b[i]-a[i];
            if(Math.abs(d)<1e-12){if(a[i]<lo[i]||a[i]>hi[i])return null;continue;}
            double s=(lo[i]-a[i])/d,t=(hi[i]-a[i])/d;
            enter=Math.max(enter,Math.min(s,t));exit=Math.min(exit,Math.max(s,t));
            if(enter>exit)return null;
        }
        return new double[]{enter,exit};
    }
}
