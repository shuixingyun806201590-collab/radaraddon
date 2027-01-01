package com.yourname.radaraddon.testflight.craft;

/** All speeds are VS world m/s. Run once per server tick. */
public final class FlightLaw {
    private FlightLaw(){}
    public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}
    public static double approach(double old,double demand,double up,double down) {
        return old+clamp(demand-old,-down,up);
    }
    static double smooth(double value){
        double t=Double.isNaN(value)?0:clamp(value,0,1);
        return t*t*(3-2*t);
    }
    public static double highSpeedAuthority(double speed,boolean pitchAxis){
        return highSpeedAuthority(speed,pitchAxis,false);
    }
    static double highSpeedAuthority(double speed,boolean pitchAxis,boolean manual){
        // Ease into the final stops without a discontinuity at 280 m/s.
        double floor=manual?(pitchAxis?.22:.28):(pitchAxis?.60:.68);
        return floor+(1-floor)*(1-smooth((speed-175)/105));
    }
    public static double lowSpeedAuthority(double speed){
        return .25+.75*smooth((speed-12)/30);
    }
    static double assistRate(double demand,double measured,double limit,boolean mouse){
        return clamp(demand-measured,-limit,limit)*(mouse?.52:.24);
    }
    public static double airDensity(double y){
        return Double.isFinite(y)?Math.max(.22,Math.exp(-Math.max(0,y-64)/620)):1;
    }
    public static double normalLoad(double last,double up,double forwardSpeed,double pitchRate){
        double g=up-Math.max(0,forwardSpeed)*pitchRate/9.81;
        if(!Double.isFinite(g) || !Double.isFinite(last))return 1;
        return last+.28*(clamp(g,-12,18)-last);
    }
    public static double strain(double last,double g){
        if(!Double.isFinite(g) || !Double.isFinite(last))return 0;
        if(g>6.5)return Math.min(1,last+Math.min(.020,(g-6.5)*.0115));
        if(g< -3)return Math.max(-1,last-Math.min(.025,(-3-g)*.012));
        return g<=5.5?approach(last,0,.03,.03):last;
    }
    public static double pilotAuthority(double strain){
        return 1-.55*smooth((strain-.70)/.30);
    }
    public static double inducedDrag(double speed,double g,double density){
        double excess=Math.abs(g)-1.5;
        if(!(speed>20 && excess>0 && density>0))return 0;
        double bleed=.22*excess*excess*clamp(100/speed,.5,2)*density;
        return smooth((speed-20)/10)*Math.min(18,bleed);
    }
    static final double STALL_NOSE=Math.sin(Math.toRadians(12));
    public static double stallRecovery(double speed,double noseY,double pitchRate,double clearance){
        if(!(clearance>6 && speed<28 && noseY>STALL_NOSE))return 0;
        return .32*smooth((28-speed)/12)*smooth((noseY-STALL_NOSE)/.28)
                *smooth((.35-pitchRate)/.25);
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
    // Preserve the lever setting. Only engine output tapers in the final two m/s.
    static double limitedThrottle(double throttle,double speed,double cap) {
        return throttle*clamp((cap-speed)/2,0,1);
    }

    static double speedBrake(boolean auto,boolean assist,double target,double cap,double speed,double output,double aid) {
        double normal=auto && assist ? brake(target,speed,output,aid) : 0;
        // Disabling pilot assistance must not disable the server limit.
        return speed>cap+1 ? Math.max(normal,brake(cap,speed,output,Math.max(.25,aid))) : normal;
    }

    public static double brake(double target,double speed,double throttle,double aid) {
        return throttle>.05?0:Math.min(9,Math.max(0,speed-target-1)*.35)*aid;
    }
    public static double axis(int keys,int positive,int negative) {
        return ((keys&positive)!=0?1:0)-((keys&negative)!=0?1:0);
    }
}
