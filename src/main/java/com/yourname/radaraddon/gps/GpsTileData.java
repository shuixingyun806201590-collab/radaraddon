package com.yourname.radaraddon.gps;

/** CPU-only snapshot. The public constructor always takes a defensive copy.
 * Only the disk worker owns the reusable arrays, never a reader of a published tile. */
public final class GpsTileData {
    private final int lod,rx,rz;
    private final int[] colors;
    private final short[] heights;
    private final byte[] quality;
    private final long[] chunkMask;
    public int lod(){return lod;}
    public int rx(){return rx;}
    public int rz(){return rz;}
    public int[] colors(){return colors;}
    public short[] heights(){return heights;}
    public byte[] quality(){return quality;}
    public long[] chunkMask(){return chunkMask;}

    public static final int SIDE=256, PIXELS=SIDE*SIDE, BLANK=0xff05080c;
    public static final short UNKNOWN_HEIGHT=Short.MIN_VALUE;
    public static final byte UNKNOWN=0, LEGACY=1, SEED=2, DH=3, OBSERVED=4;
    public GpsTileData(int lod,int rx,int rz,int[] colors,short[] heights,byte[] quality,long[] chunkMask) {
        this(lod,rx,rz,colors,heights,quality,chunkMask,true);
    }

    // Internal factory for the fresh arrays created by the decoder.
    static GpsTileData takeDecoded(int lod,int rx,int rz,int[] colors,short[] heights,byte[] quality,long[] chunkMask) {
        return new GpsTileData(lod,rx,rz,colors,heights,quality,chunkMask,false);
    }

    // The slot must have been removed from the completed-write pool under the store monitor.
    // The new coordinates belong to the wrapper, not to the storage.
    GpsTileData rekeyCompleted(int lod,int rx,int rz) {
        if(this.lod==lod && this.rx==rx && this.rz==rz)return this;
        return new GpsTileData(lod,rx,rz,colors,heights,quality,chunkMask,false);
    }

    private GpsTileData(int lod,int rx,int rz,int[] colors,short[] heights,byte[] quality,long[] chunkMask,boolean copy) {
        if(colors==null||heights==null||quality==null||chunkMask==null||colors.length!=PIXELS
                ||heights.length!=PIXELS||quality.length!=PIXELS||chunkMask.length!=4)
            throw new IllegalArgumentException("GPS tile array size");
        this.lod=lod;this.rx=rx;this.rz=rz;
        this.colors=copy?colors.clone():colors;
        this.heights=copy?heights.clone():heights;
        this.quality=copy?quality.clone():quality;
        this.chunkMask=copy?chunkMask.clone():chunkMask;
    }

    // Preserve the former record's component identity semantics, including array identity.
    @Override public boolean equals(Object o) {
        return o instanceof GpsTileData t && lod==t.lod && rx==t.rx && rz==t.rz
                && colors==t.colors && heights==t.heights && quality==t.quality && chunkMask==t.chunkMask;
    }
    @Override public int hashCode() {
        int h=(lod*31+rx)*31+rz;
        h=(h*31+colors.hashCode())*31+heights.hashCode();
        return (h*31+quality.hashCode())*31+chunkMask.hashCode();
    }
    public static boolean blank(int color){return (color>>>24)==0||(color&0xffffff)==(BLANK&0xffffff);}
    public static boolean coordinates(int lod,int rx,int rz){
        if(lod<0||lod>7)return false;
        long span=256L<<lod;
        return Math.abs((long)rx*span)<=30_000_000L+span&&Math.abs((long)rz*span)<=30_000_000L+span;
    }
}
