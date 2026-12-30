package com.yourname.radaraddon.testflight.craft;

/** One pilot lease owns the engine phase, even if the airframe is rebuilt. */
public final class PropellerEngine {
    public static final int TOGGLE=1<<11;
    public static final int DURATION=200;
    private int phase;
    private boolean on;

    // All seat types share this policy. A hovering aircraft may have no airspeed.
    static boolean resumeFlight(double speed,double clearance){
        return speed>=4 || clearance>1.5;
    }

    void start(boolean running){
        on=running;
        phase=running?DURATION:0;
    }

    boolean toggle(double speed,double clearance){
        if(on && !(speed<=.75 && clearance<=1.5))return false;
        on=!on;
        return true;
    }
    boolean on(){return on;}
    boolean stopped(){return phase==0 && !on;}
    int phase(){return phase;}

    void tick(){
        if(on && phase<DURATION)phase++;
        else if(!on && phase>0)phase--;
    }

    public static double speed(int phase){
        double t=FlightLaw.clamp(phase,0,DURATION)/DURATION;
        return t*t*(3-2*t);
    }

    double speed(){return speed(phase);}

    // Phase still drives the visual and audio coast-down, never residual thrust.
    double demand(double throttle){
        return on?throttle*speed():0;
    }
}
