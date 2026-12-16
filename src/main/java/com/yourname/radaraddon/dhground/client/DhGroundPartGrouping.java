package com.yourname.radaraddon.dhground.client;

/** Spatial group key; layout bit prevents reuse across grouping modes. */
final class DhGroundPartGrouping {
    private DhGroundPartGrouping() {}
    static long key(int x,int z,boolean wide) {
        long gx=Math.floorDiv(x,wide?4:2);
        long gz=Math.floorDiv(z,4);
        return (gx<<33) | ((gz&0x7fffffffL)<<2) | (wide?1L:0L);
    }

    // Detailed near terrain produces the densest triangles. Group 2x2 instead
    // of 2x4 there. Two layout bits prevent cross-layout reuse on a tier change.
    static long detailed(int x, int z) {
        return ((long)Math.floorDiv(x,2)<<33) | ((Math.floorDiv(z,2)&0x7fffffffL)<<2) | 2L;
    }
}
