package com.yourname.radaraddon.campaign.front;

/** Missing posts survive chunk unload, player re-entry and saves. A wave is shared by all observers. */
public final class FrontRoster {
    public static final int WAVE=400, BATCH=5, INTERVAL=6, CHARGE_REST=1400;
    public final FrontWatch watch=new FrontWatch();
    public long missing;
    public long due, chargeAfter;
    private int available;
    private long next;

    /** A wave leaves a garrison and has a separate window for the other side. */
    public int sortie(int us,int them,boolean contact,long time,int side,long seed) {
        int surge=assault(us,them,contact,time);
        if(surge!=0 || !contact || time<chargeAfter || us<10 || them<1 || us*2<them) return surge;
        long phase=Math.floorMod(time+Math.floorMod(seed,CHARGE_REST)+(side>0?CHARGE_REST/2:0),CHARGE_REST);
        return phase<240?waveSize(us):0;
    }
    private static int waveSize(int us) {
        return Math.min(15,Math.min(us-5,Math.max(5,us*2/5)));
    }

    public void lost(int slot,long time) {
        watch.lost(slot);
        if(missing==0){due=time+WAVE;available=0;}
        missing|=1L<<slot;
    }
    public boolean replacement(int slot){return (missing&(1L<<slot))!=0;}
    public boolean ready(long time,int limit) {
        if(missing==0)return false;
        if(time>=due){due=time+WAVE;available=Math.max(BATCH,limit/3);next=time;}
        return available>0 && time>=next;
    }
    public void joined(int slot,long time){
        if(!replacement(slot))return;
        watch.joined(slot);
        missing&=~(1L<<slot);
        available--;next=time+INTERVAL;
    }
    public int assault(int us,int them,boolean contact,long time) {
        if(!contact || us<10 || them<1 || us-them<Math.max(4,us/5) || time<chargeAfter)return 0;
        return waveSize(us);
    }
}
