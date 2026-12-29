package com.yourname.radaraddon.vessel;

/** Sparse 10-bit axes. Parts use a fixed local bias, hulls use the yard minimum. */
public record VesselCells(int[] positions, int[] materials, byte[] effects) {
    public static final int LIMIT = 65536, DETAIL = 1 << 29, MASK = 0xffffff;
    public static final int[] DELTA = {1, 1024, 1048576};
    public static int key(int x, int y, int z) { return x | y << 10 | z << 20; }
    public static int axis(int key, int a) { return key >>> (10 * a) & 1023; }
    public static int neighbor(int key, int a, int sign) {
        return (axis(key,a)+sign & ~1023) == 0 ? key + sign*DELTA[a] : -1;
    }
    // 0 full, otherwise three thicknesses for each oriented face, from its low/high edge.
    public static int shape(int material) { return material >>> 24 & 31; }
    public static float edge(int material, int axis, int side) {
        int shape = shape(material)-1;
        if (shape < 0 || shape/6 != axis || shape/3%2 == side) return side;
        float width = switch (shape%3) { case 0 -> .1875f; case 1 -> .5f; default -> .75f; };
        return side == 1 ? width : 1-width;
    }
    public long revision() {
        long hash = 0;
        for (int i=0; i<positions.length; ++i) {
            long v = ((long)positions[i]<<32 ^ materials[i]) + effects[i]*0x9e3779b97f4a7c15L;
            v = (v ^ v>>>30)*0xbf58476d1ce4e5b9L;
            hash += (v ^ v>>>27)*0x94d049bb133111ebL;
        }
        return hash;
    }
}
