package com.yourname.radaraddon.testflight.craft;

import static com.yourname.radaraddon.testflight.craft.FlightLaw.clamp;

/** World axes, +Z at yaw 0. Positive Minecraft yaw turns toward -X. */
public final class RotorLaw {
    private RotorLaw() {}
    // A held input in the existing unsigned-short key field. It never toggles normal hover.
    public static final int SIGHT_HOLD = 1 << 12;
    public static int sightKey(boolean rotary, boolean airborneView) {
        return rotary && airborneView ? SIGHT_HOLD : 0;
    }

    static double sightHeight(double previous, double worldY, int keys, boolean flying) {
        if (!flying || (keys & SIGHT_HOLD)==0) return Double.NaN;
        return Double.isFinite(previous) ? previous : Double.isFinite(worldY) ? worldY : Double.NaN;
    }

    // The existing vertical loop provides the derivative term, 2.8 * (climb - vy).
    public static double sightClimb(double targetY, double worldY) {
        return clamp((targetY-worldY)*.55,-2.5,2.5);
    }

    public static final double GRAVITY=10;
    public static final double MAIN_LIFT_SCALE=3;

    public static double ratedThrust(double previous,boolean tail){
        return tail?previous:previous*MAIN_LIFT_SCALE;
    }

    /** A seat uses the built-in drive. Unpiloted rotors retain an optional external shaft. */
    public static double spin(double shaft,boolean seated,boolean commanded,boolean wingman,float integrity){
        if(!(integrity>=.05f))return 0;
        if(seated)return 1;
        if(shaft>0)return Math.min(shaft,1.25);
        // AI already has a dedicated force controller. Its rotor command is visual only.
        return commanded && !wingman?1:0;
    }

    public static boolean insufficient(double lift,double weight){
        return Double.isFinite(weight) && weight>0 && lift>=0 && lift<=weight;
    }

    public static double climb(double previous,int steps,int step){
        return clamp(previous+steps*step,-8,12);
    }

    /** Manual flight uses disk attitude, never a zero-speed set point. */
    public static double[] manual(double capacity,double mass,double collective,
                                  double upX,double upY,double upZ){
        double accel=mass>0 && capacity>0?clamp(collective,0,1)*capacity/mass:0;
        return new double[]{upX*accel,upY*accel,upZ*accel};
    }

    // Game balance in VS m/s and m/s². Keep normal tilt response and the full
    // weight allowance, but don't convert excess lifting capacity into unlimited acceleration.
    public static void limitManual(double[] thrust,double vy){
        double horizontal=Math.hypot(thrust[0],thrust[2]);
        if(horizontal>6){
            // Smooth knee at 6, approaching 10 on very light or multi-rotor builds.
            double excess=horizontal-6;
            double scale=(6+4*excess/(4+excess))/horizontal;
            thrust[0]*=scale;
            thrust[2]*=scale;
        }
        // Preserve trim and weak rotors. Limit only surplus lift on ascent.
        double maxLift=GRAVITY+clamp(18-vy,-GRAVITY,8);
        thrust[1]=clamp(thrust[1],-8,maxLift);
    }

    /** Trim only acceleration along travel, preserving hover support and steering. */
    public static double speedDrag(double speed,double along,double cap){
        if(speed<=0 || speed<=cap-2)return 0;
        double trim=Math.max(0,along)*(1-FlightLaw.limitedThrottle(1,speed,cap));
        return (trim+FlightLaw.brake(cap,speed,0,1))/speed;
    }

    /** Multiply world X/Z velocity by this coefficient for passive drag.
     *  The second term makes sustained high-speed flight settle near 85 m/s.
     *  Bound braking on takeover of a ship that is already far above that speed. */
    public static double dragRate(double vx,double vz){
        double speed=Math.hypot(vx,vz);
        if(speed==0)return 0;
        double fast=Math.max(0,speed-65);
        return Math.min(28,speed*speed/1100+fast*fast/120)/speed;
    }

    /** Limit the step on very light builds and make level-flight trim reachable. */
    public static double collective(double current,int clicks,double weight,double capacity,int pct){
        if(!(capacity>0))return 0;
        if(!(weight>0) || !Double.isFinite(weight))return clamp(current+clicks*pct*.01,0,1);
        double trim=weight/capacity;
        double step=Math.min(pct*.01,trim*.18);
        for(int i=0;i<Math.abs(clicks);i++){
            double next=clamp(current+Math.signum(clicks)*step,0,1);
            current=(next-trim)*(current-trim)<0?trim:next;
        }
        return current;
    }

    public static double pitch(double angle,double input){
        return clamp(angle+input*3,-65,65);
    }

    // Signed shortest rotation vector in world axes. Dampen angular rate, not pitch.
    public static double[] attitude(double x,double y,double z,double w,
            double wx,double wy,double wz,double response,double tail){
        double sin=Math.sqrt(x*x+y*y+z*z);
        double k=sin<1e-9?0:Math.copySign(2*Math.atan2(sin,Math.abs(w))/sin,w);
        double gain=clamp(response,.65,1.35);
        double yaw=.55+.45*clamp(tail,0,1);
        return new double[]{
            clamp((k*x*28-wx*9)*gain,-8,8),
            clamp((k*y*24-wy*8)*yaw,-6*yaw,6*yaw),
            clamp((k*z*32-wz*10)*gain,-10,10)};
    }

    // x,y,z acceleration supplied by the rotor disk, including weight support.
    // Never synthesize missing thrust, even in auto hover or while braking.
    public static double[] hover(double capacity,double mass,double yaw,double forward,double right,
                                  double vx,double vy,double vz,double climb,double aid) {
        if(!(mass>0 && capacity>0))return new double[3];
        double sin=Math.sin(yaw),cos=Math.cos(yaw);
        double f=forward*6, r=right*6;
        double gain=.7+aid*.8;
        double x=(-sin*f-cos*r-vx)*gain;
        double z=(cos*f-sin*r-vz)*gain;
        double limit=Math.min(8,capacity/mass*.65);
        double factor=Math.min(1,limit/Math.max(.001,Math.hypot(x,z)));
        x*=factor;z*=factor;
        double y=clamp(GRAVITY+2.8*(climb-vy),2,18);
        // Cap disk tilt while descending, then scale the complete vector to the available force.
        double tilt=Math.min(1,y*.8/Math.max(.001,Math.hypot(x,z)));
        x*=tilt;z*=tilt;
        double norm=Math.sqrt(x*x+y*y+z*z);
        double scale=capacity/mass/norm;
        scale=Math.min(1,scale);
        return new double[]{x*scale,y*scale,z*scale};
    }
}
