package com.yourname.radaraddon.campaign.client;

import java.util.Arrays;
import java.util.BitSet;

/** Sweep spans of a 45-degree hatch or a vertical red/blue boundary, emitting only at changes. */
final class XaeroSweep {
    private final boolean diagonal;
    private final BitSet active=new BitSet(), next=new BitSet();
    private int[] start=new int[256];
    XaeroSweep(boolean diagonal) { this.diagonal=diagonal; }
    void interval(int a,int b,double y) {
        next.set((int)Math.ceil((a+y)/10),(int)Math.ceil((b+y)/10));
    }
    void edge(int x) { next.set(x); }
    void advance(ThreatCanvas c,int y) {
        if(next.length()>start.length) start=Arrays.copyOf(start,Math.max(next.length(),2*start.length));
        active.xor(next);
        for(int i=active.nextSetBit(0);i>=0;i=active.nextSetBit(i+1)) {
            if (next.get(i)) start[i]=y;
            else if (diagonal) c.mapLine(10*i-start[i],start[i],10*i-y,y,.68,0xe57272,.125f);
            else XaeroViewport.front(c,i,start[i],i,y,XaeroTerritory.BLUE);
        }
        active.clear(); active.or(next);
        next.clear();
    }
}
