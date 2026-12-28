package com.yourname.radaraddon.fleet;

/** Game units only. Short motor, ballistic coast; never accepts a target or steering command. */
public final class S25OPhysics {
    // 180 m/s game motor ceiling. The short burn reaches it from a stationary launcher;
    // this is a thrust ceiling, not a hard clamp of inherited aircraft velocity.
    public static final double MUZZLE_SPEED=3.4, MAX_SPEED=9.0, THRUST=.13;
    public static final double GRAVITY=.0245, DRAG=.9985, RANGE=3000;
    public static final int BURN_TICKS=50, MAX_AGE=900, ARM_TICKS=12;
    public static final float POWER=12;
    private S25OPhysics() {}
    public static double[] step(double x,double y,double z,int age,boolean wet) {
        double speed=Math.sqrt(x*x+y*y+z*z);
        if(!Double.isFinite(speed))return new double[]{0,-GRAVITY,0};
        double factor = speedFactor(speed, age, wet);
        return new double[]{x*factor,y*factor-GRAVITY,z*factor};
    }
    public static double speedFactor(double speed,int age,boolean wet) {
        // Thrust follows current motion: no cruise hold, lift, or radar/laser correction.
        double factor=wet?.78:DRAG;
        if(!wet&&age<BURN_TICKS&&speed>1e-8)
            factor+=Math.min(THRUST,Math.max(0,MAX_SPEED-speed))/speed;
        return factor;
    }
}

