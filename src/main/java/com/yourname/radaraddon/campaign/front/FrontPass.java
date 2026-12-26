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
    /** Test a full-width swath. Two isolated risers are acceptable, a cliff,
     * sustained staircase or unsupported outer track is not. */
    public static boolean clearGiant(int k,int from,int to,int half,Floor floor){
        if(half<1||half>12||Math.abs((long)from-to)>128)return false;
        int stride=2*half+1;
        int[] rows=new int[7*stride];
        int dir=Integer.compare(to,from);
        for(int row=0,m=from;;m+=dir,row++){
            int low=Integer.MAX_VALUE,high=Integer.MIN_VALUE,last=UNKNOWN;
            for(int j=0;j<stride;j++){
                int y=floor.height(k+j-half,m);
                if(y==UNKNOWN || (j>0 && Math.abs((long)y-last)>2))return false;
                low=Math.min(low,y);high=Math.max(high,y);
                if((long)high-low>Math.min(4,half))return false;
                if(row>0 && Math.abs((long)y-rows[(row+6)%7*stride+j])>2)return false;
                if(row>=3 && Math.abs((long)y-rows[(row+4)%7*stride+j])>3)return false;
                if(row>=6 && Math.abs((long)y-rows[(row+1)%7*stride+j])>4)return false;
                rows[row%7*stride+j]=last=y;
            }
            if(m==to)return true;
        }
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
