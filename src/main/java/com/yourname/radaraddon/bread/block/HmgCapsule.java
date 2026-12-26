package com.yourname.radaraddon.bread.block;

/** Earliest contact between a swept HMG round and a box, including the two end caps. */
final class HmgCapsule {
    static final double RADIUS=.35;
    private HmgCapsule() {}

    /** Parameter on [start,end], or positive infinity. An inflated box alone clips too much at corners. */
    static double first(double x,double y,double z,double ex,double ey,double ez,
                        double x0,double y0,double z0,double x1,double y1,double z1) {
        double dx=ex-x, dy=ey-y, dz=ez-z;
        // Each of the six face planes can split the sweep once. Within each interval
        // the vector to the closest point is linear, so we can solve |p+v*t|²=r².
        double t=0;
        for (int i=0;i<7 && t<1;i++) {
            double end=Math.min(next(x,dx,x0,x1,t),Math.min(next(y,dy,y0,y1,t),next(z,dz,z0,z1,t)));
            double mid=(t+end)*.5;
            double px=offset(x+t*dx,x0,x1), py=offset(y+t*dy,y0,y1), pz=offset(z+t*dz,z0,z1);
            double c=px*px+py*py+pz*pz-RADIUS*RADIUS;
            if (c<=1.e-12) return t;
            double vx=offset(x+mid*dx,x0,x1)==0 ? 0 : dx;
            double vy=offset(y+mid*dy,y0,y1)==0 ? 0 : dy;
            double vz=offset(z+mid*dz,z0,z1)==0 ? 0 : dz;
            double a=vx*vx+vy*vy+vz*vz, b=px*vx+py*vy+pz*vz;
            double discriminant=b*b-a*c;
            if (b<0 && discriminant>=-1.e-12*a) {
                double dt=c/(-b+Math.sqrt(Math.max(0,discriminant)));
                if (dt<=end-t+1.e-12) return Math.min(end,t+dt);
            }
            t=end;
        }
        return Double.POSITIVE_INFINITY;
    }

    private static double offset(double p,double lo,double hi) { return p<lo ? p-lo : p>hi ? p-hi : 0; }

    private static double next(double p,double d,double lo,double hi,double t) {
        if (d==0) return 1;
        double a=(lo-p)/d,b=(hi-p)/d;
        return Math.min(a>t && a<1 ? a : 1,b>t && b<1 ? b : 1);
    }
}
