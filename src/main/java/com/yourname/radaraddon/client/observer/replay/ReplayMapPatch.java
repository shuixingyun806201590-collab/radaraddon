package com.yourname.radaraddon.client.observer.replay;

/** Raw unknown samples stay transparent. The overview displays a fading matte in their place. */
public record ReplayMapPatch(double x, double z, double step, int side, int[] colors, short[] heights,
                             boolean relief, int known, String note, ReplayMapMatte matte) {
    public ReplayMapPatch { colors = colors.clone(); heights = heights.clone(); }
    public double span() { return step * (side - 1); }
    /** Native-resolution surface colour. Never interpolates a known pixel with an unknown neighbour. */
    public int displayColor(int px,int pz) {
        int index=pz*side+px,color=colors[index];
        if((color>>>24)==0)return matte==null?ReplayMapMatte.FOG:matte.color(px,pz);
        return color;
    }
}
