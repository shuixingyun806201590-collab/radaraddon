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
    /** One 20 Hz control packet. Use the short arc at the yaw seam and bound combined slew. */
    public boolean follow(CraftAim target){
        double dy=Math.IEEEremainder(target.yaw-yaw,360),dp=target.pitch-pitch;
        double delta=Math.hypot(dy,dp);
        if(delta<.02){set(target.yaw,target.pitch);return true;}
        double gain=Math.min(-Math.expm1(-12.0/20),4.5/delta);
        move(dy*gain,dp*gain);
        return false;
    }
    public void move(double yaw,double pitch){set(this.yaw+yaw,this.pitch+pitch);}
}
