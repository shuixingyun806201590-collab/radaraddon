package com.yourname.radaraddon.testflight.craft;

/** Bounded rate PI, fixed server dt. Integrator cannot wind up against an actuator limit. */
public final class CraftRateServo {
    private double integral;
    public void reset(){integral=0;}
    public double step(double demand,double measured,double gain,double authority,double limit){
        double error=demand-measured;
        if(!Double.isFinite(error))throw new IllegalArgumentException("non-finite body rate");
        // An old trim must not cancel a new turn while the body is stationary short of the target.
        if(Math.abs(demand)>.02 && Math.abs(measured)<.05 && demand*integral<0)integral=0;
        // Slow continuous trim: a hard capture gate can strand a weak actuator short of the target.
        double proposed=CraftMix.clamp(integral+error*.05*.0035,-.06,.06);
        double output=(error*gain+proposed)*authority;
        if(Math.abs(output)<limit || Math.signum(error)!=Math.signum(output))integral=proposed;
        return CraftMix.clamp((error*gain+integral)*authority,-limit,limit);
    }
}
