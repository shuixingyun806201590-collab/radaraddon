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
    int vehicleCap(){return this==MOBILE?2:com.yourname.radaraddon.campaign.siege.SiegeDirector.TANK_CAP;}
    String nextVehicle(boolean n90,boolean ifv,boolean ifvReady,int live){
        if(live>=vehicleCap())return null;
        if(has(MECHANIZED) && !n90)return "radaraddon:n90m";
        if(has(MOTORIZED) && (this==MOBILE || !ifv) && ifvReady)return "radaraddon:ifv8";
        if(has(MECHANIZED) && (this!=GROUND || ifv || live<2))return "radaraddon:z90m";
        return null;
    }
}
