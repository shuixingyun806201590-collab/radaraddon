package com.yourname.radaraddon.testflight.craft;

/** Immutable server-to-Lua snapshot; never carries a world or player onto the Lua thread. */
public record CraftFrame(long deadline, boolean manual, double throttle, double pitch, double roll,
                         double lookX, double lookY, double lookZ, double yaw,
                         double density, double pitchLimit, double sideLimit) {
    public CraftFrame {
        density=bound(density,.22,1);
        pitchLimit=bound(pitchLimit,0,1);
        sideLimit=bound(sideLimit,0,1);
        throttle=bound(throttle,0,1);
        pitch=bound(pitch,-pitchLimit,pitchLimit);
        roll=bound(roll,-sideLimit,sideLimit);
        yaw=bound(yaw,-sideLimit,sideLimit);
    }
    public CraftFrame(long deadline,boolean manual,double throttle,double pitch,double roll,double x,double y,double z,double yaw){
        this(deadline,manual,throttle,pitch,roll,x,y,z,yaw,1,1,1);
    }
    public CraftFrame(long deadline,boolean manual,double throttle,double pitch,double roll,double x,double y,double z){this(deadline,manual,throttle,pitch,roll,x,y,z,0);}
    private static double bound(double value,double min,double max) {
        return Math.max(min,Math.min(max,Double.isFinite(value)?value:0));
    }
    double jetThrust(){return throttle*500000*density;}
    // Commands are already limited per axis. Only cap the sum on a shared surface.
    double surface(double degrees){
        double limit=15*Math.max(pitchLimit,sideLimit);
        return bound(degrees,-limit,limit);
    }
    public boolean live() { return System.nanoTime() - deadline < 0; }
}
