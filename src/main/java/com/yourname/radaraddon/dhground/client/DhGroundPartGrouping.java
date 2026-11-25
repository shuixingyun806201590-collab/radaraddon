package com.yourname.radaraddon.dhground.client;

/** Spatial group key; layout bit prevents reuse across grouping modes. */
final class DhGroundPartGrouping {
    private DhGroundPartGrouping() {}
    static long key(int x,int z,boolean wide) {
        long gx=Math.floorDiv(x,wide?4:2);
        long gz=Math.floorDiv(z,4);
        return (gx<<33) | ((gz&0xffffffffL)<<1) | (wide?1L:0L);
    }
}
