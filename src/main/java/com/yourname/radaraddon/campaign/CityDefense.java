package com.yourname.radaraddon.campaign;

import static com.yourname.radaraddon.campaign.CityCorps.*;
import com.yourname.radaraddon.campaign.soldier.SquadTemplate;

/** Unordered pairs. Both sides already have the same city site key in the operation atlas. */
public enum CityDefense {
    GROUND(MOTORIZED,MECHANIZED),
    MOBILE(MOTORIZED,AIR_ASSAULT),
    GUARD(MECHANIZED,AIR_ASSAULT),
    HUNTER(MOTORIZED,BIONIC);

    private static final CityDefense[] PAIRS=values();
    public final CityCorps first,second;
    private final int a,b;
    CityDefense(CityCorps first,CityCorps second){
        this.first=first;this.second=second;
        a=first.strength();
        b=second.strength();
    }
    public static CityDefense forSite(int slot,long site){
        return forSite(slot,site,false);
    }
    /** No pair was stored by the old atlas. Never reroll the defenders of an existing operation. */
    public static CityDefense forSite(int slot,long site,boolean legacy){
        long x=site+0x9e3779b97f4a7c15L*(slot+1L);
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
        x=(x^(x>>>27))*0x94d049bb133111ebL;
        long mixed=x^(x>>>31);
        if(!legacy && (mixed&3)==3)return HUNTER;
        return PAIRS[Math.floorMod(mixed,3)];
    }
    public boolean has(CityCorps corps){return first==corps || second==corps;}
    public CityCorps owner(int order){
        return first.fields(order)?first:second.fields(order)?second:null;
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
    int subquota(int raw,SquadTemplate template){
        CityCorps corps=owner(template.order);
        return corps==null?0:quota(raw,corps)/corps.strength()*template.size();
    }
    int vehicleCap(){return this==GROUND?3:2;}
    boolean sharedMotor(){return this==GROUND || this==HUNTER;}
    static final String N1000="radaraddon:n1000";
    static final String S50="radaraddon:s50";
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
        // The first heavy slot is either an N90 or an S50, never both.
        if(has(BIONIC) && nReady)return S50;
        if(has(MECHANIZED)){
            if(nReady)return N90;
            if(zReady)return Z90;
        }
        if(has(MOTORIZED) && tankReady)return N54;
        return has(MOTORIZED) && ifvReady?IFV:null;
    }
}
