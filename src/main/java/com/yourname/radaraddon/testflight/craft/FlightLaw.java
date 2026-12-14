package com.yourname.radaraddon.testflight.craft;

/** All speeds are VS world m/s. Run once per server tick. */
public final class FlightLaw {
    private FlightLaw(){}
    public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}
    public static double approach(double old,double demand,double up,double down) {
        return old+clamp(demand-old,-down,up);
    }
    public static double throttle(double old,double speed,double target,double acceleration) {
        if(target<=0)return approach(old,0,.035,.12);
        double demand=clamp(old+(target-speed)*.004-acceleration*.035,0,1);
        if(speed>target+4)demand=0;
        return approach(old,demand,.035,.09);
    }
    public static double adjust(double value,int steps,double increment,double max) {
        return clamp(value+steps*increment,0,max);
    }
    public static double brake(double target,double speed,double throttle,double aid) {
        return throttle>.05?0:Math.min(9,Math.max(0,speed-target-1)*.35)*aid;
    }
    public static double axis(int keys,int positive,int negative) {
        return ((keys&positive)!=0?1:0)-((keys&negative)!=0?1:0);
    }
}
