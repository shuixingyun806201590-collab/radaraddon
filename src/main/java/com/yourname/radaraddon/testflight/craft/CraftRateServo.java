package com.yourname.radaraddon.testflight.craft;

/** Bounded rate PI, fixed server dt. Integrator cannot wind up against an actuator limit. */
public final class CraftRateServo {
    private double integral;
    public void reset(){integral=0;}
    public double step(double demand,double measured,double gain,double authority,double limit){
        double error=demand-measured;
        // Learn trim only near capture. Integrating a long saturated turn stores a second, unwanted turn.
        boolean trim=Math.abs(demand)<.15 && Math.abs(measured)<.25;
        double proposed=trim?CraftMix.clamp(integral+error*.05*.015,-.06,.06):integral*.9;
        double output=(error*gain+proposed)*authority;
        if(Math.abs(output)<limit || Math.signum(error)!=Math.signum(output))integral=proposed;
        return CraftMix.clamp((error*gain+integral)*authority,-limit,limit);
    }
}
