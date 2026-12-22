package com.yourname.radaraddon.campaign.front;

/** Virtual departure times, one per roster slot. No terrain tickets or entity allocations. */
public final class FrontApproach {
    public static final int REAR=250;
    // The district edge is oriented along increasing major coordinates.
    // Offset a *particular* post along that edge's unit normal. Adding 250
    // on the minor axis alone leaves only 177 m on a 45-degree border.
    public static int rearMajor(FrontEdge e,int k,int side){
        return rearMajor(e,k,side,REAR);
    }
    public static int rearMajor(FrontEdge e,int k,int side,int distance){
        int rise=e.minor(e.bx(),e.bz())-e.minor(e.ax(),e.az());
        return k-(int)Math.round(side*distance*rise/Math.hypot(e.hi()-e.lo(),rise));
    }
    public static int rearMinor(FrontSector area,int k,int side){
        return rearMinor(area,k,side,REAR);
    }
    public static int rearMinor(FrontSector area,int k,int side,int distance){
        var e=area.edge();
        int run=e.hi()-e.lo(),rise=e.minor(e.bx(),e.bz())-e.minor(e.ax(),e.az());
        return area.line(k,side)+(int)Math.round(side*distance*run/Math.hypot(run,rise));
    }
    // Recover the section followed by an observer flying along the same
    // normal. A 45-degree approach is 177 blocks away on the major axis.
    public static int observedPost(FrontEdge e,int k,int m){
        int run=e.hi()-e.lo(),rise=e.minor(e.bx(),e.bz())-e.minor(e.ax(),e.az());
        if(rise==0)return k;
        int delta=m-e.at(k),side=delta<0?-1:1;
        double slope=(double)rise/run;
        double offset=delta-side*(FrontDepth.offset(e,0)-8);
        if(offset*side<=0)return k;
        return k+(int)Math.round(offset*slope/(1+slope*slope));
    }
    // Virtual travel is used only for distant combat and never as a physical spawn offset.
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
