package com.yourname.radaraddon.testflight.craft;

import static com.yourname.radaraddon.testflight.craft.FlightLaw.clamp;

/** Server-side attitude targets. Keyboard overrides are independent on each axis. */
final class RotorSteering {
    double yaw, pitch;
    private boolean yawOverride, pitchOverride;

    void start(double heading,double angle){
        yaw=Math.IEEEremainder(heading,360);
        pitch=clamp(angle,-65,65);
        yawOverride=pitchOverride=false;
    }

    void resetPitch(double angle){
        pitch=clamp(angle,-65,65);
        pitchOverride=false;
    }

    void update(double mouseYaw,double mousePitch,double rudder,double forward,boolean manual,boolean hover){
        if(manual || rudder!=0){
            yaw=Math.IEEEremainder(yaw+rudder*3,360);
            yawOverride=!manual;
        }else if(yawOverride){
            double delta=Math.IEEEremainder(mouseYaw-yaw,360);
            yawOverride=Math.abs(delta)>3;
            yaw=yawOverride?Math.IEEEremainder(yaw+Math.copySign(3,delta),360):mouseYaw;
        }else yaw=mouseYaw;

        // In hover the forward axis commands translation, not pitch.
        if(hover)return;
        if(manual || forward!=0){
            pitch=RotorLaw.pitch(pitch,forward);
            pitchOverride=!manual;
        }else{
            double target=clamp(mousePitch,-65,65);
            pitchOverride=pitchOverride && Math.abs(target-pitch)>3;
            pitch=pitchOverride?pitch+Math.copySign(3,target-pitch):target;
        }
    }
}
