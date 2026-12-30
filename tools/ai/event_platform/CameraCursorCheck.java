package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.testflight.craft.CraftAim;

public final class CameraCursorCheck {
    public static void main(String[] args) {
        var g = new FlightPhotoGimbal();
        var cam = new CraftAim();
        cam.set(178,1);
        g.begin(cam);
        for(int i=0;i<120;i++) g.soft(cam,1./60,-164,11);
        if(Math.abs(cam.yaw()+164)>.01 || Math.abs(cam.pitch()-11)>.01)throw new AssertionError();
        if(g.inputYaw()!=178 || g.inputPitch()!=1)throw new AssertionError("flight intent moved");
        g.update(cam,.02,false,0,0);
        if(g.inputYaw()!=178 || g.inputPitch()!=1)throw new AssertionError("release");
        g.update(cam,.02,true,25,5);
        if(g.mouse(2.49,0,1,0,2000000000L))throw new AssertionError();
        if(!g.mouse(.02,0,1,0,2000000100L))throw new AssertionError();
        System.out.println("PASS independent flight cursor, yaw seam, release, 2.5 degree hard break");
    }
}
