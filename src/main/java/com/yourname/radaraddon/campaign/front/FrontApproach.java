package com.yourname.radaraddon.campaign.front;

/** Virtual departure times, one per roster slot. No terrain tickets or entity allocations. */
public final class FrontApproach {
    public static final int REAR=250;
    private final long[] start;
    public FrontApproach(int count){start=new long[count];}
    public void reset(int slot){start[slot]=0;}
    public int distance(int slot,long now,boolean armor){
        if(start[slot]==0 || now<start[slot]-1)start[slot]=now+1;
        // Foot 4 m/s, tracked column 5 m/s. Leave the last metres to the physical route.
        long elapsed=now-(start[slot]-1);
        return REAR-(int)Math.min(REAR-(armor?32:28),elapsed/(armor?4:5));
    }
}
