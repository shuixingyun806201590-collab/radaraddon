package com.yourname.radaraddon.rounds;

/** A short, bounded visual prediction. Never used for game decisions. */
public final class RoundMotion {
    public static final int REFRESH = 6, EXPIRE = 16;
    public double x,y,z, dx,dy,dz;
    public int age;
    public void reset(double x,double y,double z,double dx,double dy,double dz) {
        this.x=x; this.y=y; this.z=z;
        this.dx=dx; this.dy=dy; this.dz=dz;
        age=0;
    }
    public void advance() {
        x+=dx; y+=dy; z+=dz; age++;
    }
    public boolean needsUpdate(double px,double py,double pz,double vx,double vy,double vz) {
        return age>=REFRESH || squared(px-x,py-y,pz-z)>0.25 || squared(vx-dx,vy-dy,vz-dz)>0.0625;
    }
    private static double squared(double x,double y,double z) { return x*x+y*y+z*z; }
}
