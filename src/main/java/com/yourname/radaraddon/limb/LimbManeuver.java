package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.CoreCommand;

/** Server-side input edges. No client supplied speeds or timers. */
public final class LimbManeuver {
	private int held;
    private boolean braking;

    public void update(CoreCommand c,int keys,long now,double speed) {
        int move=keys&15;
        if ((move&2)==0) braking=false;
        else if ((held&2)==0) braking=speed>0.5;
        held=move;
        c.manual=true;
        c.low=(move&3)==3;
        c.dash=false;
        c.turn=0;
        int z=(move&1)-((move>>1)&1), x=((move>>3)&1)-((move>>2)&1);
        c.brake=c.low || braking || (x==0 && z==0);
        boolean sprint=(keys&32)!=0;
        double norm=Math.max(1,Math.hypot(x,z));
        c.speed=c.brake?0:z*(z<0?5:sprint?18:5)/norm;
        c.side=c.brake?0:x*(sprint?7:4)/norm;
    }

    /** Move relative to the view. Keep reverse as backing up and limit sideways view divergence. */
    public static void follow(CoreCommand c,double yaw) {
        if (c.brake || !Double.isFinite(yaw) || c.speed==0 && c.side==0) return;
        double lateral=Math.toDegrees(Math.atan2(c.side,Math.abs(c.speed)));
        double error=Math.IEEEremainder(yaw+Math.max(-65,Math.min(65,lateral)),360);
        if (Math.abs(yaw)>105) error=yaw;
        c.turn=Math.abs(error)<2 ? 0 : Math.max(-85,Math.min(85,error*2.8));
        double r=Math.toRadians(yaw), co=Math.cos(r), si=Math.sin(r);
        double z=c.speed*co-c.side*si, x=c.speed*si+c.side*co;
        double scale=Math.min(1,Math.min(7/Math.max(.01,Math.abs(x)),z<0?5/-z:1));
        c.speed=z*scale;
        c.side=x*scale;
    }
}
