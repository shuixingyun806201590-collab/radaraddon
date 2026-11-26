package com.yourname.radaraddon.dhground;

import java.util.LinkedHashMap;
import java.util.Map;

/** Pure, bounded sparse macro geography. Unknown is zero alpha, never ocean. */
public final class DhGroundMacroData {
    public static final int CELL=16000, SIDE=128, MAX_CELLS=4096;
    public static final int NEAR=128000, FAR=800000;
    public record Patch(int gx,int gz,int height,boolean water,int rgba) {}
    public record Raster(int gx,int gz,int[] rgba,int count) {}
    private final Map<Long,Patch> patches=new LinkedHashMap<>();
    public static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    /** Five independent observations: centre and four quarter points.
     * Mixed or missing classifications are unknown, not invented coastlines.
     * Colours are generic land/water proxies, not biome or block colours. */
    public static Patch classify(int gx,int gz,int[][] samples,int noWater) {
        if(samples==null || samples.length!=5) return null;
        int lo=Integer.MAX_VALUE,hi=Integer.MIN_VALUE;
        long sum=0; boolean wet=false;
        for(int i=0;i<5;i++){
            int[] s=samples[i];
            if(s==null||s.length<2||s[0]==noWater) return null;
            boolean w=s[1]!=noWater;
            if(i==0) wet=w; else if(wet!=w) return null;
            int h=w?s[1]:s[0];
            if(h<-4096||h>16384) return null;
            lo=Math.min(lo,h); hi=Math.max(hi,h); sum+=h;
        }
        if((wet && hi-lo>8)||(!wet && hi-lo>512)) return null;
        int height=(int)Math.round(sum/5.0);
        return new Patch(gx,gz,height,wet,encode(height,wet));
    }
    // ABGR: R/G are base-167 height digits, B is water coverage, A is
    // confidence. Every component <= alpha. Linear filtering preserves
    // height/class sums even across unknown transparent texels.
    public static int encode(int height,boolean wet){
        int h=Math.max(-4096,Math.min(16384,height))+4096;
        int a=166;
        return (a<<24)|((wet?a:0)<<16)|((h/167)<<8)|(h%167);
    }
    public static int decodeHeight(int rgba){return (rgba&255)+167*((rgba>>>8)&255)-4096;}
    public boolean contains(int gx,int gz){return patches.containsKey(key(gx,gz));}
    public void put(Patch p){
        if(p==null) return;
        long k=key(p.gx(),p.gz()); patches.remove(k); patches.put(k,p);
        while(patches.size()>MAX_CELLS) patches.remove(patches.keySet().iterator().next());
    }
    public int size(){return patches.size();}
    public void clear(){patches.clear();}
    public Raster raster(int centreX,int centreZ){
        int gx=centreX-SIDE/2,gz=centreZ-SIDE/2,count=0;
        int[] pixels=new int[SIDE*SIDE];
        for(Patch p:patches.values()){
            long x=(long)p.gx()-gx,z=(long)p.gz()-gz;
            if(x<0||z<0||x>=SIDE||z>=SIDE) continue;
            pixels[(int)z*SIDE+(int)x]=p.rgba(); count++;
        }
        return new Raster(gx,gz,pixels,count);
    }
}
