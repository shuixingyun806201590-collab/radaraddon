package com.yourname.radaraddon.campaign.front;

/** Half-open section of full construction strips. Use world length on diagonal borders. */
public record FrontSector(FrontEdge edge, int from, int to) {
    public static final int SLOTS=70;
    // Keep the world-aligned 32-block construction keys used by saved journals.
    // Round each half independently on sloping borders. Clip short edges, never extend them.
    public static FrontSector window(FrontEdge e) {
        int low=-Math.floorDiv(-e.lo(),32), high=Math.floorDiv(e.hi(),32);
        if(high<=low)return null;
        double scale=Math.hypot(e.bx()-e.ax(),e.bz()-e.az())/(e.hi()-e.lo());
        int strips=Math.min(high-low,2*(int)Math.round(6/scale));
        int start=low+(high-low-strips)/2;
        return new FrontSector(e,start*32,(start+strips)*32);
    }
    public static FrontSector at(FrontEdge e, int major) {
        int first=-Math.floorDiv(-e.lo(),32)*32, end=Math.floorDiv(e.hi(),32)*32;
        if(first>=end || major<first-32 || major>=end+32)return null;
        FrontSector bounds=window(e);
        int span=32*(int)Math.round(192*(e.hi()-e.lo())/(32*Math.hypot(e.bx()-e.ax(),e.bz()-e.az())));
        if(major>=bounds.from && major<bounds.to){
            first=bounds.from;
            end=bounds.to;
        }else if(major<bounds.from && bounds.from>first)end=bounds.from;
        else if(major>=bounds.to && bounds.to<end)first=bounds.to;
        int start=first+Math.floorDiv(Math.max(0,Math.min(major,end-1)-first),span)*span;
        return new FrontSector(e,start,Math.min(end,start+span));
    }
    public long key(){return edge.key(Math.floorDiv(from,32),edge.home(),70);}
    public int strength(int target){
        double scale=Math.hypot(edge.bx()-edge.ax(),edge.bz()-edge.az())/(edge.hi()-edge.lo());
        return Math.min(target,Math.max(2,(int)Math.round((to-from)*scale*target/175)));
    }
    public int post(int slot,int count){return from+(2*slot+1)*(to-from)/(2*count);}
    public int clamp(int k){return Math.max(from,Math.min(to-1,k));}
    public int line(int k,int side){return FrontPlan.center(edge,k,side,0);}
    public int exit(int k,int side){
        int strip=Math.floorDiv(k,32);
        long seed=edge.key(strip,side,0);
        int width=11+FrontPlan.pick(seed+89,12);
        int first=strip*32+FrontPlan.pick(seed+57,33-width);
        return k-first<width/2?first:first+width-1;
    }
    public int width(int k,int side){return FrontDepth.width(FrontEdge.mix(edge.seed()+side*7141L),k,0);}
    /** A stable roll and the same third vehicle even after leaving and returning. */
    public int tanks(boolean home,double probability){
        long roll=FrontEdge.mix(key()^0x4e3534L);
        if((roll>>>11)*0x1.0p-53>=probability)return 0;
        return (roll&8)!=0 && ((roll&16)!=0)==home?2:1;
    }
}
