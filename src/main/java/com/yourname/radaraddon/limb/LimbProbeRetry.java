package com.yourname.radaraddon.limb;

/** A blocked aim retreats briefly, then tries a higher arc on alternating sides. */
final class LimbProbeRetry {
    private int pressure, remaining, attempts, cooldown;
    private double x,y,z,side;
    void reset() { pressure=remaining=attempts=cooldown=0; }
    boolean active() { return remaining>0; }

    boolean guide(double[] goal,double[] tip,double[] root,boolean obstructed,int seed) {
        if (tip==null) return false;
        if (attempts!=0 && sq(goal[0]-x)+sq(goal[1]-y)+sq(goal[2]-z)>4) reset();
        if (cooldown>0) cooldown--;
        if (remaining==0) {
            pressure=obstructed ? pressure+1 : Math.max(0,pressure-1);
            if (pressure<4 || cooldown>0 || attempts>=2) return false;
            x=goal[0]; y=goal[1]; z=goal[2];
            pressure=0;
            side=((seed+attempts++)&1)==0 ? 1 : -1;
            remaining=12;
        }
        double dx=x-root[0], dz=z-root[2], d=Math.max(.5,Math.hypot(dx,dz));
        if (remaining>8) {
            for (int i=0;i<3;i++) goal[i]=tip[i]+.16*(root[i]-tip[i]);
            goal[1]+=.3;
        } else {
            double w=Math.sin(Math.PI*remaining/12.0);
            goal[0]-=side*w*1.55*dz/d;
            goal[1]+=w*(1.6+.5*attempts);
            goal[2]+=side*w*1.55*dx/d;
        }
        if (--remaining==0) cooldown=12;
        return true;
    }

    private static double sq(double x) { return x*x; }
}
