package com.yourname.radaraddon.campaign.front;

/** Missing posts survive chunk unload, player re-entry and saves. A wave is shared by all observers. */
public final class FrontRoster {
    public static final int WAVE=1200, BATCH=3, INTERVAL=50, CHARGE_REST=2400;
    public long missing;
    public long due, chargeAfter;
    private int available;
    private long next;

    /** Balanced fronts used to wait forever for a numerical advantage. Limit each
     * sortie to a few occupied posts, stagger the sides and keep the original cooldown. */
    public int sortie(int us,int them,boolean contact,long time,int side,long seed) {
        int surge=assault(us,them,contact,time);
        if(surge!=0 || !contact || time<chargeAfter || us<10 || them<1 || us<them-3) return surge;
        long phase=Math.floorMod(time+Math.floorMod(seed,CHARGE_REST)+(side>0?CHARGE_REST/2:0),CHARGE_REST);
        return phase<200 ? Math.min(4,us/5) : 0;
    }

    public void lost(int slot,long time) {
        if(missing==0){due=time+WAVE;available=0;}
        missing|=1L<<slot;
    }
    public boolean replacement(int slot){return (missing&(1L<<slot))!=0;}
    public boolean ready(long time,int limit) {
        if(missing==0)return false;
        if(time>=due){due=time+WAVE;available=Math.max(BATCH,limit/5);next=time;}
        return available>0 && time>=next;
    }
    public void joined(int slot,long time){
        if(!replacement(slot))return;
        missing&=~(1L<<slot);
        available--;next=time+INTERVAL;
    }
    public int assault(int us,int them,boolean contact,long time) {
        if(!contact || us<10 || them<1 || us-them<Math.max(4,us/5) || time<chargeAfter)return 0;
        return Math.min(5,Math.min(us-7,us-them));
    }
}
