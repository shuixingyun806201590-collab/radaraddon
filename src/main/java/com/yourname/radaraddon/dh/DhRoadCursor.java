package com.yourname.radaraddon.dh;

import com.yourname.radaraddon.worldgen.continent.ContinentTrunkNet;

/** Incremental square rings per viewer. Rank a small local window rather than sorting an island on tick. */
final class DhRoadCursor {
    static final long NONE = Long.MIN_VALUE;
    private final long[] pending = new long[48];
    private final int[] ranks = new int[pending.length];
    private int size, cx, cz, radius, ring, edge;
    private long sleepUntil;

    long next(double x, double z, int range, long now, ContinentTrunkNet net, DhRoadProgress progress) {
        int u=(int)Math.floor(x/16),v=(int)Math.floor(z/16);
        if(range!=radius || Math.abs(cx-u)>4 || Math.abs(cz-v)>4) {
            cx=u; cz=v; radius=range; ring=edge=size=0; sleepUntil=0;
        }
        if(now<sleepUntil) return NONE;
        int end=(radius+15)/16+4;
        for(int n=0;n<192 && size<pending.length && ring<=end;n++) {
            int r=ring, dx=0,dz=0;
            if(r>0) {
                int t=edge%(2*r);
                switch(edge/(2*r)) {
                    case 0 -> {dx=t-r; dz=-r;}
                    case 1 -> {dx=r; dz=t-r;}
                    case 2 -> {dx=r-t; dz=r;}
                    default -> {dx=-r; dz=r-t;}
                }
            }
            if(++edge>=8*r) { ring++; edge=0; }
            int a=cx+dx,b=cz+dz;
            long key=DhPoiUpdates.key(a,b);
            if(progress.has(key) || !net.nearby(a*16,b*16)) continue;
            double xx=a*16+8-x, zz=b*16+8-z;
            if(xx*xx+zz*zz>(range-11.314)*(range-11.314)) continue;
            int tier=net.roadPriority(a,b);
            if(tier<0) continue;
            pending[size]=key;
            ranks[size++]=r/12*64+tier*12+r%12;
        }
        while(size>0) {
            int i=0;
            for(int k=1;k<size;k++) if(ranks[k]<ranks[i]) i=k;
            long key=pending[i];
            pending[i]=pending[--size]; ranks[i]=ranks[size];
            if(!progress.has(key)) return key;
        }
        if(ring>end) { ring=edge=0; sleepUntil=now+1200; }
        return NONE;
    }
}
