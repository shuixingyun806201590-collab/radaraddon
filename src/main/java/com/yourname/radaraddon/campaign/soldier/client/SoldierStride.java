package com.yourname.radaraddon.campaign.soldier.client;

import com.yourname.radaraddon.campaign.soldier.SoldierRigPlan;

/** Shared pose indices. Only the root transform interpolates between snapshots. */
public final class SoldierStride {
    // The four wire stances double as the static slice indices.
    public static final int WALK=4, LOW=8, CRAWL=10, READY=12;
    public static final int KNEEL_AIM=14, PRONE_AIM=15, KICK=16, SIZE=19;
    private SoldierStride(){}

    public static double phase(int id){
        // Multiplicative hashing spreads even consecutively allocated entity ids across one cycle.
        return ((id*0x9e3779b9)>>>8)*0x1.0p-24;
    }

    public static double cycleLength(int stance){
        return stance==2?.93:SoldierRigPlan.STRIDE[stance==0?SoldierRigPlan.RUN:SoldierRigPlan.WALK_LOW];
    }

    public static int frame(int stance,boolean raised,boolean recoil,double phase,boolean moving){
        if(recoil)return KICK+(stance==3?0:stance);
        if(!moving)return raised?aim(stance):stance;
        int quarter=(int)Math.floor(phase*4)&3;
        if(stance==1)return LOW+(quarter>>1);
        if(stance==2)return CRAWL+(quarter>>1);
        return raised || stance==3?READY+(quarter>>1):WALK+quarter;
    }

    private static int aim(int stance){
        return stance==1?KNEEL_AIM:stance==2?PRONE_AIM:3;
    }

    static int next(int slice){
        if(slice>=KICK)return aim(slice-KICK);
        if(slice>=KNEEL_AIM || slice<WALK)return slice;
        if(slice<LOW)return WALK+((slice-WALK+1)&3);
        return slice^1;
    }
}
