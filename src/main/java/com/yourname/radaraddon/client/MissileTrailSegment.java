package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/** Camera-relative endpoints and smoke ages, sorted globally for translucent compositing. */
public final class MissileTrailSegment {
    // Private to a single trail pass. A segment may be reset only when outside the heap.
    private Vec3 a,b,sideA,sideB;
    private double ageA,ageB,widthA,widthB,distanceSquared;
    private long seed;

    MissileTrailSegment() {}
    public MissileTrailSegment(Vec3 a,Vec3 b,Vec3 sideA,Vec3 sideB,double ageA,double ageB,
 double widthA,double widthB,double distanceSquared,long seed){
        reset(a,b,sideA,sideB,ageA,ageB,widthA,widthB,distanceSquared,seed);
    }
    void reset(Vec3 a,Vec3 b,Vec3 sideA,Vec3 sideB,double ageA,double ageB,
 double widthA,double widthB,double distanceSquared,long seed){
        this.a=a;this.b=b;this.sideA=sideA;this.sideB=sideB;
        this.ageA=ageA;this.ageB=ageB;this.widthA=widthA;this.widthB=widthB;
        this.distanceSquared=distanceSquared;this.seed=seed;
    }
    void release(){a=b=sideA=sideB=null;}
    public Vec3 a(){return a;}
    public Vec3 b(){return b;}
    public Vec3 sideA(){return sideA;}
    public Vec3 sideB(){return sideB;}
    public double ageA(){return ageA;}
    public double ageB(){return ageB;}
    public double widthA(){return widthA;}
    public double widthB(){return widthB;}
    public double distanceSquared(){return distanceSquared;}
    public long seed(){return seed;}
}
