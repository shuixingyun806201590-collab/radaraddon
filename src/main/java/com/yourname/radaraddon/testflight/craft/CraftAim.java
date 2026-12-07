package com.yourname.radaraddon.testflight.craft;

/** World-space mouse target. Never accumulate passenger/seat rotations into this state. */
public final class CraftAim {
    private double yaw, pitch;
    public double yaw(){return yaw;}
    public double pitch(){return pitch;}
    public void set(double yaw,double pitch){
        if(!Double.isFinite(yaw)||!Double.isFinite(pitch))throw new IllegalArgumentException("non-finite aim");
        this.yaw=Math.IEEEremainder(yaw,360);this.pitch=CraftMix.clamp(pitch,-89,89);
    }
    public void move(double yaw,double pitch){set(this.yaw+yaw,this.pitch+pitch);}
}
