package com.yourname.radaraddon.campaign;

import java.util.BitSet;
import java.util.function.IntConsumer;

/** Pure grid operations. Neighbours never wrap at a row boundary or cross a diagonal gap. */
public final class ControlGrid {
    private ControlGrid(){}
    public static BitSet connected(BitSet blue, BitSet origins, int width, int height) {
        BitSet seen=(BitSet)origins.clone();
        seen.and(blue);
        int[] queue=new int[blue.cardinality()];
        int end=0;
        for(int i=seen.nextSetBit(0);i>=0;i=seen.nextSetBit(i+1))queue[end++]=i;
        for(int head=0;head<end;head++){
            int i=queue[head];
            for(int side=0;side<4;side++){
                if(side==0 && i%width==0 || side==1 && i%width==width-1)continue;
                int k=i+(side==0?-1:side==1?1:side==2?-width:width);
                if(k<0 || k>=width*height || seen.get(k) || !blue.get(k))continue;
                seen.set(k);queue[end++]=k;
            }
        }
        return seen;
    }
    public static boolean liberated(boolean city,boolean nodes,int held,int land){
        return city && nodes && land>0 && 10L*held>=9L*land;
    }
    public static void disc(int cx,int cz,int radius,int width,int height,IntConsumer visit){
        for(int j=Math.max(0,cz-radius);j<=Math.min(height-1,cz+radius);j++)
            for(int i=Math.max(0,cx-radius);i<=Math.min(width-1,cx+radius);i++)
                if((i-cx)*(i-cx)+(j-cz)*(j-cz)<=radius*radius)visit.accept(i+j*width);
    }
}
