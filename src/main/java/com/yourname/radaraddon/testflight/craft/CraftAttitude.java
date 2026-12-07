package com.yourname.radaraddon.testflight.craft;

/** F15 actuator signs, body +Z forward. Attitude error, never velocity steering or extra forces. */
public final class CraftAttitude {
    private CraftAttitude() {}
    public static CraftAxes solve(double x,double y,double z,double upX,double upY,
                                  double wx,double wy,double wz) {
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Double.isFinite(upX)||!Double.isFinite(upY)||!Double.isFinite(wx)||!Double.isFinite(wy)||!Double.isFinite(wz))throw new IllegalArgumentException("non-finite attitude");
        double heading=Math.atan2(x,z);
        double elevation=Math.atan2(y,Math.hypot(x,z));
        // Bank into the turn; wings return level as heading error closes. Near vertical, reduce bank demand.
        double bank=-CraftMix.clamp(heading*.8,-Math.toRadians(50),Math.toRadians(50))*Math.hypot(x,z);
        double rollError=bank-Math.atan2(upX,upY);
        rollError=Math.atan2(Math.sin(rollError),Math.cos(rollError));
        return new CraftAxes(CraftMix.clamp(-elevation*1.8-wx*.45,-.9,.9),
            CraftMix.clamp(rollError*1.6-wz*.5,-.9,.9),
            CraftMix.clamp(-heading*.65+wy*.35,-.5,.5));
    }
}
