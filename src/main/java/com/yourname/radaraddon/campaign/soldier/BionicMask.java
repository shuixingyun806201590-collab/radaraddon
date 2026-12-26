package com.yourname.radaraddon.campaign.soldier;

/** Shared thresholds for the thermal visor, breathing loop and stress filter. */
final class BionicMask {
    private BionicMask(){}
    static boolean breathing(boolean smoke,double haze){return smoke || haze>.02;}
    static boolean active(boolean smoke,double haze,double rain,double storm){
        return breathing(smoke,haze) || rain>=.95 || rain>=.65 && storm>=.6;
    }
    static int weight(int severity){return (Math.max(0,Math.min(35,severity))+3)/4;}
}
