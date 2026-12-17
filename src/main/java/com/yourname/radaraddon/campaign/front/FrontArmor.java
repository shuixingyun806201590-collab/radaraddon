package com.yourname.radaraddon.campaign.front;

/** A single set of three seats shared by both sides of one front section.
 * A sector's stable roll can be met by escalating pressure. Survivors are not
 * culled by a falling curve, and re-entry cannot reroll the composition. */
public final class FrontArmor {
    public static final String MODEL="N-54";
    public static final long RESPAWN=6000;
    public static final int CAP=3;
    private final long[] due=new long[CAP];
    public long[] timers(){return due.clone();}
    public void restore(long now,long[] ticks){
        for(int i=0;i<Math.min(CAP,ticks.length);i++)due[i]=Math.min(now+RESPAWN,Math.max(0,ticks[i]));
    }
    // Slots 0 and 1 are opponents. Only the side with two vehicles may take slot 2.
    public static int side(int slot,int ours,int theirs){
        if(ours<1 || theirs<1 || ours+theirs>CAP)return -1;
        return switch(slot){case 0,1->slot; case 2->ours==2?0:theirs==2?1:-1;default->-1;};
    }
    public int requested(FrontSector section,FrontPressure pressure,boolean home){
        return section.tanks(home,pressure.tankChance());
    }
    public void destroyed(int slot,long now){due[slot]=now+RESPAWN;}
    public boolean ready(int slot,long now){return now>=due[slot];}
}
