package com.yourname.radaraddon.client.observer.replay;

/** Worker result. Raw unknown samples stay transparent; the display alone marks them as a neutral survey grid. */
public record ReplayMapPatch(double x, double z, double step, int side, int[] colors, short[] heights,
                             boolean relief, int known, String note) {
    public ReplayMapPatch { colors = colors.clone(); heights = heights.clone(); }
    public double span() { return step * (side - 1); }
    /** Native-resolution surface colour. Never interpolates a known pixel with an unknown neighbour. */
    public int displayColor(int px,int pz) {
        int index=pz*side+px,color=colors[index];
        if((color>>>24)==0) {
            if((px&15)==0||(pz&15)==0)return 0xff405665;
            return ((px+pz)&15)<2?0xff344957:0xff283b49;
        }
        return color;
    }
}
