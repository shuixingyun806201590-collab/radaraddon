package com.yourname.radaraddon.testflight.craft;

import java.util.UUID;

public final class CrashRules {
    private CrashRules(){}
    /** Only a verified flight-seat departure can stand in for ownership on an unclaimed hull. */
    public static boolean owner(UUID pilot,boolean verifiedExit,UUID claim,UUID insurance,UUID core){
        if(pilot==null)return false;
        if(claim!=null && !claim.equals(pilot))return false;
        if(insurance!=null && !insurance.equals(pilot))return false;
        if(core!=null && !core.equals(pilot))return false;
        return verifiedExit || claim!=null || insurance!=null || core!=null;
    }
    public static boolean contact(double bottom,double terrain,boolean descending){
        return descending && Double.isFinite(bottom) && Double.isFinite(terrain) && bottom<=terrain+.4;
    }
}
