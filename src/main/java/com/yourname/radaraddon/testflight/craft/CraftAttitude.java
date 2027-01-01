package com.yourname.radaraddon.testflight.craft;

/** F15 actuator signs, body +Z forward. Attitude error, never velocity steering or extra forces. */
public final class CraftAttitude {
    private CraftAttitude() {}
    /** Desired body rates, not surface angles. Full world-up removes bank-induced heading cross coupling. */
    public static CraftAxes rates(double x,double y,double z,double ux,double uy,double uz){
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Double.isFinite(ux)||!Double.isFinite(uy)||!Double.isFinite(uz))throw new IllegalArgumentException("non-finite attitude");
        double dot=ux*x+uy*y+uz*z;
        double a=uy*x-ux*y,b=z-uz*dot;
        double heading=Math.hypot(a,b)<1e-5?0:Math.atan2(a,b);
        // Keep the wings level for sight corrections. Blend both bank and pull in
        // together so that crossing the fine-aim boundary never kicks the nose.
        double turn=FlightLaw.smooth((Math.abs(heading)-Math.toRadians(12))/Math.toRadians(33));
        double bank=-turn*CraftMix.clamp(heading*1.35,-Math.toRadians(72),Math.toRadians(72));
        // Do not hunt an undefined horizon in a vertical climb/dive.
        double horizon=CraftMix.clamp(Math.hypot(ux,uy)/.3,0,1);
        double rollError=bank-Math.atan2(ux,uy);
        rollError=Math.atan2(Math.sin(rollError),Math.cos(rollError));
        double pitchError=-Math.atan2(y,Math.hypot(x,z));
        // Pull through the bank even when the target is directly behind the aircraft.
        double established=CraftMix.clamp(1-Math.abs(rollError)/1.1,0,1);
        pitchError-=turn*established*.32*horizon;
        // Fade the bounded rate, otherwise a target behind us saturates the rudder again.
        double yawRate=CraftMix.clamp(dead(Math.atan2(x,z),.002)*3.8,-.50,.50);
        return new CraftAxes(CraftMix.clamp(dead(pitchError,.002)*4,-1.35,1.35),
            CraftMix.clamp(dead(rollError,.005)*3.8*horizon,-2.10,2.10),
            yawRate*(1-.96*turn));
    }
    /** Keyboard overrides the commanded rate on that axis only. Positive body yaw turns left. */
    static CraftAxes commanded(CraftAxes aim,int keys,double level,double pitchAuth,double sideAuth,double pilot){
        double pitch=(keys&12)==0?aim.pitch():FlightLaw.axis(keys,8,4)*1.50;
        double roll=(keys&48)==0?CraftMix.clamp(aim.roll()*level,-2.20,2.20):FlightLaw.axis(keys,32,16)*2.35;
        double yaw=(keys&768)==0?aim.yaw():FlightLaw.axis(keys,256,512)*.50;
        return new CraftAxes(pitch*pitchAuth*pilot,roll*sideAuth*pilot,yaw*sideAuth);
    }
    private static double dead(double e,double zone){return Math.copySign(Math.max(0,Math.abs(e)-zone),e);}
}
