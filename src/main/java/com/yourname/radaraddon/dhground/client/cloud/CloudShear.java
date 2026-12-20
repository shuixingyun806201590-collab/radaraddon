package com.yourname.radaraddon.dhground.client.cloud;

/**
 * Relative offsets over the common server front. Circular trajectories avoid
 * unbounded sliding away from the parent weather and wrapping a shear texture.
 * Always subtract the tick epoch before floating point conversion.
 */
public final class CloudShear {
    private CloudShear() {}
    private static double angle(long tick, double partial, int period) {
        return ((Math.floorMod(tick, period) + partial) / period) * (2.0 * Math.PI);
    }
    public static float lowX(long t,double p){ return (float)(104.0 * Math.sin(angle(t,p,4800))); }
    public static float lowZ(long t,double p){ return (float)(65.0 * Math.cos(angle(t,p,4800))); }
    public static float highX(long t,double p){ return (float)(830.0 * Math.sin(angle(t,p,8400))); }
    public static float highZ(long t,double p){ return (float)(645.0 * Math.cos(angle(t,p,8400))); }
    // Direction of a falling streak: positive gradient in altitude, negative
    // horizontal world velocity. The wind is the derivative of the low drift.
    public static float rainX(long t,double p){
        return (float)((com.yourname.radaraddon.weather.WeatherMotion.driftX(t,p)+104.0*Math.PI/120.0*Math.cos(angle(t,p,4800)))/45.0);
    }
    public static float rainZ(long t,double p){
        return (float)((com.yourname.radaraddon.weather.WeatherMotion.driftZ(t,p)-65.0*Math.PI/120.0*Math.sin(angle(t,p,4800)))/45.0);
    }
    private static double ramp(double y, double lo, double hi) {
        double a = Math.max(0,Math.min(1,(y-lo)/(hi-lo)));
        return a*a*(3-2*a);
    }
    // Keep these smooth weights identical to the density and history passes.
    public static double offsetX(long t,double p,double y){
        return lowX(t,p)*(1-ramp(y,250,1600)) + highX(t,p)*ramp(y,680,3190);
    }
    public static double offsetZ(long t,double p,double y){
        return lowZ(t,p)*(1-ramp(y,250,1600)) + highZ(t,p)*ramp(y,680,3190);
    }
}
