package com.yourname.radaraddon.campaign.front;

/** A single set of four seats shared by both sides of one front section.
 * A sector's stable roll can be met by escalating pressure. Survivors are not
 * culled by a falling curve, and re-entry cannot reroll the composition. */
public final class FrontArmor {
    public static final String MODEL="N-54";
    public static final long RESPAWN=6000;
    public static final int CAP=4;
    /** Physical budget is shared in two passes. Persistent slots, losses and reserves stay intact. */
    public static int seats(int rank,int sectors,int budget){
        if(rank<0 || rank>=sectors || rank>=budget)return 0;
        return budget-sectors>rank?2:1;
    }
    /** Rotate only if the budget cannot give each occupied sector a first vehicle. */
    public static int allocation(int index,int sectors,int budget,long time){
        if(sectors<=0 || index<0 || index>=sectors)return 0;
        int start=budget>=sectors?0:Math.floorMod(time/RESPAWN,sectors);
        return seats(Math.floorMod(index-start,sectors),sectors,budget);
    }
    public static String standard(long section,int slot){
        return (FrontEdge.mix(section+slot)&1)==0?"n54":"ifv8";
    }
    private final long[] due=new long[CAP];
    public long[] timers(){return due.clone();}
    public void restore(long now,long[] ticks){
        for(int i=0;i<Math.min(CAP,ticks.length);i++)due[i]=Math.min(now+RESPAWN,Math.max(0,ticks[i]));
    }
    /** Existing saves keep their actual owner. Only unallocated seats roll. */
    public static int side(int slot,int ours,int theirs){
        if(slot<0 || ours<0 || theirs<0 || ours+theirs>CAP || slot>=ours+theirs)return -1;
        if(ours==0 || theirs==0)return ours==0?1:0;
        return slot<2?slot:slot<=ours?0:1;
    }
    public static int grant(long key,int slot,long wave,int us,int them,boolean watched){
        double lead=(us-them)/(double)Math.max(12,us+them);
        double chance=.5-Math.min(.48,Math.max(-.48,lead*(watched?.83:.30)));
        long bits=FrontEdge.mix(key^FrontEdge.mix(wave*41+slot+1L));
        return (bits>>>11)*0x1.0p-53<chance?0:1;
    }
    public static int cap(int intensity){
        return intensity>=65?4:intensity>=32?3:2;
    }
    public int requested(FrontSector section,FrontPressure pressure,boolean home){
        return section.tanks(home,pressure.tankChance());
    }
    public void destroyed(int slot,long now){due[slot]=now+RESPAWN;}
    public boolean ready(int slot,long now){return now>=due[slot];}
}
