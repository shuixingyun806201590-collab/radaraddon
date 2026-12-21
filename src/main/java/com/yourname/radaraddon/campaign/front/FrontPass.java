package com.yourname.radaraddon.campaign.front;

/** A short strip across the friendly lip, ending in no man's land.
 * Candidate checks never accept an unknown floor. The navigation driver still plans the approach. */
public final class FrontPass {
    private FrontPass(){}
    public static final int UNKNOWN=Integer.MIN_VALUE;
    @FunctionalInterface public interface Floor {int height(int major,int minor);}
    public static int candidate(int base,int turn,int from,int to,int half){
        if(turn==0)return base;
        int index=(turn-1)%18;
        if(index>=16)return (index==16?from-1-half:to+half);
        return base+(index%2==0?1:-1)*(index/2+1)*8;
    }
    public static boolean clear(int k,int from,int to,int half,Floor floor){
        // A legacy diagonal front can be ceil(sqrt(2) * 72) + 7 m
        // from the boundary, plus the 18 m approach. Bound even malformed saves.
        if(half<1||half>12||Math.abs((long)from-to)>128)return false;
        int previous=UNKNOWN;
        for(int m=from;;m+=Integer.signum(to-from)){
            int min=Integer.MAX_VALUE,max=Integer.MIN_VALUE;
            for(int j=-half;j<=half;j++){
                int y=floor.height(k+j,m);
                if(y==UNKNOWN)return false;
                min=Math.min(min,y);max=Math.max(max,y);
                if(max-min>1)return false;
            }
            if(previous!=UNKNOWN && Math.abs(max-previous)>1)return false;
            previous=max;
            if(m==to)return true;
        }
    }
}
