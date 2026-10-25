package com.yourname.radaraddon.client.observer.replay;

/** Immutable worker result. Unknown pixels stay transparent; heights are used only when the whole patch has them. */
public record ReplayMapPatch(double x, double z, double step, int side, int[] colors, short[] heights,
                             boolean relief, int known, String note) {
    public ReplayMapPatch { colors = colors.clone(); heights = heights.clone(); }
    public double span() { return step * (side - 1); }
}
