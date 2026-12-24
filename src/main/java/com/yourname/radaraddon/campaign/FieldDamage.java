package com.yourname.radaraddon.campaign;

/** The living-entity explosion curve used by WeaponEntityBlast, with full exposure on open ground. */
public final class FieldDamage {
    private FieldDamage(){}
    public static double explosion(double radius,double gap){
        if(!Double.isFinite(radius)||!Double.isFinite(gap)||radius<=0||gap<0||gap>=radius)return 0;
        double exposure=1-gap/radius;
        return (exposure*exposure+exposure)*.5*7*radius+1;
    }
}
