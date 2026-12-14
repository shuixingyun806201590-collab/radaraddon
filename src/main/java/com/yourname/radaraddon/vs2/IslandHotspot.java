package com.yourname.radaraddon.vs2;

import net.minecraft.core.BlockPos;

/** Server tick time only. Compare totals over the same observation window. */
public record IslandHotspot(BlockPos pos, int blockId, long totalNs, int tier) {
    public static final int MAX=48;
    public static final long MIN_NS_PER_TICK=5_000L;
    public static int severity(long ns,long leader,int ticks) {
        if(ticks<=0 || ns<MIN_NS_PER_TICK*ticks || leader<=0) return 0;
        double share=(double)ns/leader;
        if(share>=0.70 || ns>=250_000L*ticks) return 3;
        if(share>=0.25 || ns>=50_000L*ticks) return 2;
        return share>=0.05 ? 1 : 0;
    }
}
