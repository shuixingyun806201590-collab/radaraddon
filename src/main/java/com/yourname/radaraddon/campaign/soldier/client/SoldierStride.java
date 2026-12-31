package com.yourname.radaraddon.campaign.soldier.client;

/** Advance by travelled distance, independent of frame rate or snapshot jitter. */
public final class SoldierStride {
    public static final int STEPS=8, WALK=4, LOW=WALK+STEPS, READY=LOW+STEPS, SIZE=READY+STEPS;
    private SoldierStride(){}
    public static int frame(int stance,boolean recent,double phase,boolean moving){
        if(stance==2)return 2;
        boolean up=stance==3 || recent && stance==0;
        if(!moving)return up?3:stance;
        int first=up?READY:stance==1?LOW:WALK;
        return first+Math.floorMod((int)Math.floor(phase*STEPS/2.4),STEPS);
    }
}
