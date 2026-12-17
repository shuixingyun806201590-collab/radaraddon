package com.yourname.radaraddon.campaign;

import static com.yourname.radaraddon.campaign.CityCorps.*;

/** Unordered pairs. Both sides already have the same city site key in the operation atlas. */
public enum CityDefense {
    GROUND(MOTORIZED,MECHANIZED),
    MOBILE(MOTORIZED,AIR_ASSAULT),
    GUARD(MECHANIZED,AIR_ASSAULT);

    private static final CityDefense[] PAIRS=values();
    public final CityCorps first,second;
    private final int a,b;
    CityDefense(CityCorps first,CityCorps second){
        this.first=first;this.second=second;
        a=first.template().roster(0).length;
        b=second.template().roster(0).length;
    }
    public static CityDefense forSite(int slot,long site){
        // Mix all bits, including the seed, before reducing to one of the three pairs.
        long x=site+0x9e3779b97f4a7c15L*(slot+1L);
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
        x=(x^(x>>>27))*0x94d049bb133111ebL;
        return PAIRS[Math.floorMod(x^(x>>>31),PAIRS.length)];
    }
    public boolean has(CityCorps corps){return first==corps || second==corps;}
    public CityCorps owner(int order){
        return order==first.template().order?first:order==second.template().order?second:null;
    }
    /** Keep one full squad of each before sharing any remaining manpower. Zero still ends reinforcement. */
    public int quota(int raw,CityCorps corps){
        if(raw<=0 || !has(corps))return 0;
        int pairs=Math.max(1,raw/(a+b));
        int spare=raw-pairs*(a+b);
        if(corps==first)return pairs*a;
        return pairs*b+(spare>=b?b:0);
    }
    int total(int raw){return quota(raw,first)+quota(raw,second);}
    int vehicleCap(){return this==GROUND?3:2;}
    static final String N54="radaraddon:n54", N90="radaraddon:n90m", Z90="radaraddon:z90m", IFV="radaraddon:ifv8";
    // A destroyed hull cools down independently. Virtualisation keeps the contact alive.
    static long[] trackPair(long[] old,long now,long n90,long z90){
        long[] next=old.length==4?old.clone():new long[4];
        if(next[0]!=0 && n90==0)next[2]=now+MotorRoster.DELAY;
        if(next[1]!=0 && z90==0)next[3]=now+MotorRoster.DELAY;
        next[0]=n90;next[1]=z90;
        return next;
    }
    String nextVehicle(boolean nReady,boolean zReady,boolean tankReady,boolean ifvReady,int live){
        if(live>=vehicleCap())return null;
        if(has(MECHANIZED)){
            if(nReady)return N90;
            if(zReady)return Z90;
        }
        if(has(MOTORIZED) && tankReady)return N54;
        return has(MOTORIZED) && ifvReady?IFV:null;
    }
}
