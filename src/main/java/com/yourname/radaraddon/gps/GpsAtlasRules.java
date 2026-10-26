package com.yourname.radaraddon.gps;

/** Independent bulk observation protocol. Seed preview keeps its smaller 8 by 8 grid. */
public final class GpsAtlasRules {
    public static final int GRID=32,SAMPLES=GRID*GRID,MAX_PENDING=64,MAX_RESIDENT=64,MAX_FOLDS=4096;
    public static final byte UNCHANGED=5;
    private GpsAtlasRules(){}
    public static int origin(int world,int step){return Math.floorDiv(world,GRID*step)*GRID*step;}
    public static boolean tile(int x,int z,int step){
        if(!GpsMapRules.step(step))return false;
        int span=GRID*step;return x%span==0&&z%span==0&&x>=-30_000_000&&z>=-30_000_000&&(long)x+span<=30_000_000&&(long)z+span<=30_000_000;
    }
    public static boolean inRange(double px,double pz,int x,int z,int step){
        // Reading a shared explored map is distance-independent and never samples the requested world area.
        return Double.isFinite(px)&&Double.isFinite(pz)&&tile(x,z,step);
    }
    public static long revision(int[] colors,short[] heights,byte[] quality){
        long h=0xcbf29ce484222325L;
        for(int i=0;i<SAMPLES;i++){h=(h^colors[i])*0x100000001b3L;h=(h^(heights[i]&65535))*0x100000001b3L;h=(h^quality[i])*0x100000001b3L;}
        return h==0?1:h;
    }
}
