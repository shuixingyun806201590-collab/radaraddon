package com.yourname.radaraddon.campaign.client;
import net.minecraft.world.phys.Vec3;

public class RoundCheck {
    public static void main(String[] args) {
        var c=new CampaignRoundTrack();
        c.update(1,Vec3.ZERO,new Vec3(.01,0,-1),0);
        c.sample(20.4);double before=c.z;float yaw=c.yaw;
        c.update(21,new Vec3(.2,0,-19),new Vec3(-.01,0,-1),20.4);
        c.sample(20.4);
        if(Math.abs(c.z-before)>1e-6||Math.abs(Math.IEEEremainder(c.yaw-yaw,360))>.001)throw new AssertionError();
        for(int i=1;i<=80;i++){
            c.sample(20.4+i*.25);
            if(c.z>=before)throw new AssertionError();
            before=c.z;
        }
        if(c.sample(62))throw new AssertionError();
        System.out.println("PASS campaign packet continuity, wrap, expiry");
    }
}
