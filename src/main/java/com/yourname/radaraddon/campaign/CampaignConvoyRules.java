package com.yourname.radaraddon.campaign;

/** Deterministic lifecycle gates, shared by the director and transition checks. */
public final class CampaignConvoyRules {
    public static final long QUIET_TICKS=6000;
    private CampaignConvoyRules(){}
    public static long quietSince(long now,long since,double distance,boolean projectile){
        if(!Double.isFinite(distance)&&distance!=Double.POSITIVE_INFINITY)return -1;
        if(distance<=4500||projectile)return -1;
        return since<0||since>now?now:since;
    }
    public static boolean maySleep(long now,long since,long hit){return since>=0&&now-Math.max(since,hit)>=QUIET_TICKS;}
    public static int advance(int sample,int length,boolean movable){return Math.min(length-1,Math.max(0,sample)+(movable?4:0));}
}
