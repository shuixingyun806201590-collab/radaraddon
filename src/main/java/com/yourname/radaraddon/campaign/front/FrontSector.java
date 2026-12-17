package com.yourname.radaraddon.campaign.front;

/** Half-open section of full construction strips. Use world length on diagonal borders. */
public record FrontSector(FrontEdge edge, int from, int to) {
    public static final int SLOTS=50;
    public static FrontSector at(FrontEdge e, int major) {
        int first=-Math.floorDiv(-e.lo(),32)*32, end=Math.floorDiv(e.hi(),32)*32;
        if(first>=end || major<first-32 || major>=end+32)return null;
        double scale=Math.hypot(e.bx()-e.ax(),e.bz()-e.az())/(e.hi()-e.lo());
        int span=32*(int)Math.round(200/(32*scale));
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
    /** Deterministic reservation only. No generic campaign tank is substituted for an N-54. */
    public int tanks(boolean home,double probability){
        long roll=FrontEdge.mix(key()^0x4e3534L);
        if((roll>>>11)*0x1.0p-53>=probability)return 0;
        return (roll&8)!=0 && ((roll&16)!=0)==home?2:1;
    }
}
