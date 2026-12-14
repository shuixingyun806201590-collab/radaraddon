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
        double turn=CraftMix.clamp((Math.abs(heading)-.04)/.75,0,1);
        double bank=-CraftMix.clamp(heading*1.35,-Math.toRadians(72),Math.toRadians(72));
        // Do not hunt an undefined horizon in a vertical climb/dive.
        double horizon=CraftMix.clamp(Math.hypot(ux,uy)/.3,0,1);
        double rollError=bank-Math.atan2(ux,uy);
        rollError=Math.atan2(Math.sin(rollError),Math.cos(rollError));
        double pitchError=-Math.atan2(y,Math.hypot(x,z));
        // Pull through the bank even when the target is directly behind the aircraft.
        double established=CraftMix.clamp(1-Math.abs(rollError)/1.1,0,1);
        pitchError-=turn*established*.32*horizon;
        double yawError=Math.atan2(x,z)*(1-.96*turn);
        return new CraftAxes(CraftMix.clamp(dead(pitchError,.003)*2,-.9,.9),
            CraftMix.clamp(dead(rollError,.007)*2*horizon,-1.2,1.2),
            CraftMix.clamp(dead(yawError,.003)*1.8,-.45,.45));
    }
    private static double dead(double e,double zone){return Math.copySign(Math.max(0,Math.abs(e)-zone),e);}
}
