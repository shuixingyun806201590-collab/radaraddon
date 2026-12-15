package com.yourname.radaraddon.testflight.craft;

/** One pilot lease owns the engine phase, even if the airframe is rebuilt. */
public final class PropellerEngine {
    public static final int TOGGLE=1<<11;
    public static final int DURATION=200;
    private int phase;
    private boolean on;
    private double lastDemand;

    void start(boolean running){
        on=running;
        phase=running?DURATION:0;
    }

    void toggle(){on=!on;}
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

    // Auto speed control can demand more throttle during coast-down. Keep the last powered setting.
    double propellerDemand(double throttle){
        if(on)lastDemand=throttle;
        return lastDemand*speed();
    }
}
