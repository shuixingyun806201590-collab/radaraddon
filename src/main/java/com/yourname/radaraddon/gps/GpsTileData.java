package com.yourname.radaraddon.gps;

/** CPU-only tile snapshot. Arrays are copied at the ownership boundary and never mutated by IO. */
public record GpsTileData(int lod, int rx, int rz, int[] colors, short[] heights, byte[] quality, long[] chunkMask) {
    public static final int SIDE=256, PIXELS=SIDE*SIDE, BLANK=0xff05080c;
    public static final short UNKNOWN_HEIGHT=Short.MIN_VALUE;
    public static final byte UNKNOWN=0, LEGACY=1, SEED=2, DH=3, OBSERVED=4;
    public GpsTileData {
        if(colors==null||heights==null||quality==null||chunkMask==null||colors.length!=PIXELS
                ||heights.length!=PIXELS||quality.length!=PIXELS||chunkMask.length!=4)
            throw new IllegalArgumentException("GPS tile array size");
        colors=colors.clone();heights=heights.clone();quality=quality.clone();chunkMask=chunkMask.clone();
    }
    public static boolean blank(int color){return (color>>>24)==0||(color&0xffffff)==(BLANK&0xffffff);}
    public static boolean coordinates(int lod,int rx,int rz){
        if(lod<0||lod>7)return false;
        long span=256L<<lod;
        return Math.abs((long)rx*span)<=30_000_000L+span&&Math.abs((long)rz*span)<=30_000_000L+span;
    }
}
