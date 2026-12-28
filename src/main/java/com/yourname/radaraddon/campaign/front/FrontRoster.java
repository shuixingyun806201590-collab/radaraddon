package com.yourname.radaraddon.campaign.front;

/** Missing posts survive chunk unload, player re-entry and saves. A wave is shared by all observers. */
public final class FrontRoster {
    public int smokeSpent; // one bit per five-member squad, retained across live/remote transitions
    public static final int WAVE=400, BATCH=5, INTERVAL=6, CHARGE_REST=1400;
    public final FrontWatch watch=new FrontWatch();
    public long missing,missingHigh;
    public boolean depleted(){return (missing|missingHigh)!=0;}
    public void restoreLoss(long first,long extra){
        missing=first;
        missingHigh=extra&((1L<<(FrontSector.SLOTS-64))-1);
    }
    public long due, chargeAfter;
    /** Only sections physically entered by a surviving soldier can be secured. */
    public long searched;
    public boolean secured;
    public int stable;
    public boolean manned(){return watch.manned(missing,missingHigh);}
    public int alive(){
        int n=0;
        for(int i=0;i<FrontSector.SLOTS;i++)if(watch.known(i)&& !replacement(i))n++;
        return n;
    }
    public boolean consolidate(long required,boolean present,boolean opposed){
        if(opposed || !present || required==0 || (searched&required)!=required){
            stable=0;
            // Only the contested bays are invalidated by the section controller.
            return false;
        }
        if(!secured && ++stable>=4){secured=true;return true;}
        return false;
    }
    private int available;
    private long next;
    private int waveTicks=WAVE;
    public void morale(int value){
        waveTicks=WAVE-Math.max(-100,Math.min(100,value))*(value<0?4:2);
    }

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
        if(!depleted()){due=time+waveTicks;available=0;}
        if(slot<64)missing|=1L<<slot;else missingHigh|=1L<<(slot-64);
    }
    public boolean replacement(int slot){return slot<64?(missing&(1L<<slot))!=0:(missingHigh&(1L<<(slot-64)))!=0;}
    public boolean ready(long time,int limit) {
        if(!depleted())return false;
        if(time>=due){due=time+waveTicks;available=Math.max(1,Math.max(BATCH,limit/3)*WAVE/waveTicks);next=time;}
        return available>0 && time>=next;
    }
    public void joined(int slot,long time){
        if(!replacement(slot))return;
        watch.joined(slot);
        if(slot<64)missing&=~(1L<<slot);else missingHigh&=~(1L<<(slot-64));
        available--;next=time+INTERVAL;
    }
    public int assault(int us,int them,boolean contact,long time) {
        if(!contact || us<10 || them<1 || us-them<Math.max(4,us/5) || time<chargeAfter)return 0;
        return waveSize(us);
    }
}
