package com.yourname.radaraddon.testflight.craft;

import static com.yourname.radaraddon.testflight.craft.FlightLaw.clamp;

/** World axes, +Z at yaw 0. Positive Minecraft yaw turns toward -X. */
public final class RotorLaw {
    private RotorLaw() {}

    public static double climb(double previous,int steps,int step){
        return clamp(previous+steps*step,-8,12);
    }

    // x,y,z acceleration supplied by the rotor disk, including weight support.
    // Never synthesize missing thrust, even in auto hover or while braking.
    public static double[] thrust(double capacity,double mass,double yaw,double forward,double right,
                                  double vx,double vy,double vz,double climb,boolean automatic,
                                  double collective,double aid) {
        if(!(mass>0 && capacity>0))return new double[3];
        double sin=Math.sin(yaw),cos=Math.cos(yaw);
        double f=forward*42, r=right*22;
        double gain=.7+aid*.8;
        double x=(-sin*f-cos*r-vx)*gain;
        double z=(cos*f-sin*r-vz)*gain;
        double limit=Math.min(8,capacity/mass*.65);
        double factor=Math.min(1,limit/Math.max(.001,Math.hypot(x,z)));
        x*=factor;z*=factor;
        double y=automatic?clamp(10+2.8*(climb-vy),2,18):10;
        // Cap disk tilt while descending, then scale the complete vector to the available force.
        double tilt=Math.min(1,y*.8/Math.max(.001,Math.hypot(x,z)));
        x*=tilt;z*=tilt;
        double norm=Math.sqrt(x*x+y*y+z*z);
        double scale=capacity/mass/norm;
        scale=automatic?Math.min(1,scale):scale*clamp(collective,0,1);
        return new double[]{x*scale,y*scale,z*scale};
    }
}
