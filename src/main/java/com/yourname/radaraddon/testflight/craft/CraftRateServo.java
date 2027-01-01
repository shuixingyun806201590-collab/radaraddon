package com.yourname.radaraddon.testflight.craft;

/** Rate PI. Trim is stored in actuator units, independently of the speed-scheduled feedback. */
public final class CraftRateServo {
    private double integral;
    public void reset(){integral=0;}
    public double trim(){return integral;}
    /** Feed forward the turn's aerodynamic demand; only learn trim near steady flight.
     * Otherwise a deliberate turn is integrated as a persistent aircraft imbalance. */
    public double maneuver(double demand,double measured,double gain,double authority,double limit,double speed,double arm,double degrees){
        return maneuver(demand,measured,gain,authority,limit,speed,arm,degrees,true);
    }
    public double maneuver(double demand,double measured,double gain,double authority,double limit,double speed,double arm,double degrees,boolean mouse){
        if(!Double.isFinite(speed)||speed<0||!Double.isFinite(arm)||arm<0||!Double.isFinite(degrees)||degrees<=0)
            throw new IllegalArgumentException("invalid aerodynamic feedforward");
        double error=demand-measured;
        if(!Double.isFinite(error)||!Double.isFinite(gain)||gain<0||!Double.isFinite(authority)||authority<=0||authority>1
            ||!Double.isFinite(limit)||limit<=0)throw new IllegalArgumentException("invalid rate control input");
        double ff=CraftMix.clamp(.65*demand*arm/(Math.max(120,speed)*Math.toRadians(degrees)),-limit*.4,limit*.4);
        double feedback=error*gain;
        if(mouse){
            // Increase tracking gain without adding lag. Brake the part of the measured
            // rate that exceeds the request or still points away after a reversal.
            double excess=measured-CraftMix.clamp(measured,Math.min(0,demand),Math.max(0,demand));
            feedback+=.10*error-.12*excess;
        }
        feedback*=authority;
        double proposed=integral;
        if(mouse && Math.abs(demand)<.12 && Math.abs(measured)<.2)
            proposed=CraftMix.clamp(integral+error*.05*.035*authority,-limit*.5,limit*.5);
        double output=ff+feedback+proposed;
        if(Math.abs(output)<limit||error*output<0)integral=proposed;
        return CraftMix.clamp(ff+feedback+integral,-limit,limit);
    }
    public static double feedbackScale(double speed){
        if(!Double.isFinite(speed)||speed<0)throw new IllegalArgumentException("non-finite speed");
        // CC 2.25.6 flapTickControls uses velocity squared. A 4% floor stops damping
        // compensation at 400 m/s while the actual aerodynamic gain keeps increasing.
        double ratio=80/Math.max(80,speed);
        return ratio*ratio;
    }
    public double step(double demand,double measured,double gain,double authority,double limit){
        double error=demand-measured;
        if(!Double.isFinite(error)||!Double.isFinite(gain)||gain<0||!Double.isFinite(authority)||authority<=0||authority>1
            ||!Double.isFinite(limit)||limit<=0)throw new IllegalArgumentException("invalid rate control input");
        // Schedule the rate of learning, not the already learned physical trim angle.
        // Persistent aerodynamic/engine moments may require the same trim at high speed.
        double proposed=Math.abs(measured)>.35?integral:
            CraftMix.clamp(integral+error*.05*.035*authority,-limit*.5,limit*.5);
        double feedback=error*gain*authority;
        double output=feedback+proposed;
        if(Math.abs(output)<limit || error*output<0)integral=proposed;
        return CraftMix.clamp(feedback+integral,-limit,limit);
    }
}
