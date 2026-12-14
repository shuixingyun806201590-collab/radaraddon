package com.yourname.radaraddon.industry;

import java.util.*;

/** Advance on access. The clock is server game time, never wall time. */
public final class MinePool {
    public static final int LIMIT=12, CAP=128;
    public final long[] positions=new long[LIMIT];
    public final UUID[] owners=new UUID[LIMIT];
    public final int[] stocks=new int[LIMIT], levels=new int[LIMIT];
    public int cursor,hand;
    public long epoch;

    public MinePool(long tick,int grade) { epoch=tick/100; hand=3+grade; }
    public int slot(long pos) {
        for(int i=0;i<LIMIT;i++) if(owners[i]!=null && positions[i]==pos) return i;
        return -1;
    }
    public int place(UUID owner,long pos) {
        int free=-1;
        for(int i=LIMIT-1;i>=0;i--) {
            if(owner.equals(owners[i])) return -2;
            if(owners[i]==null) free=i;
        }
        if(free>=0) {
            owners[free]=owner;
            positions[free]=pos;
            stocks[free]=0;
            levels[free]=1;
        }
        return free;
    }
    public int remove(int i) {
        int n=stocks[i];
        owners[i]=null;
        levels[i]=stocks[i]=0;
        return n;
    }
    public void settle(long tick,int grade) {
        long now=tick/100;
        if(now<=epoch) return;
        hand=3+grade;
        // At least one item per productive round. Full bins never bank time.
        long rounds=Math.min(now-epoch,(long)LIMIT*CAP);
        epoch=now;
        while(rounds-->0) {
            int budget=3+grade*2, initial=budget;
            for(int pass=1;pass<=2 && budget>0;pass++) {
                int start=cursor;
                for(int k=0;k<LIMIT && budget>0;k++) {
                    int i=(start+k)%LIMIT;
                    if(owners[i]==null || levels[i]<pass || stocks[i]>=CAP) continue;
                    stocks[i]++;
                    budget--;
                    cursor=(i+1)%LIMIT;
                }
            }
            if(initial==budget) break;
        }
    }
}
