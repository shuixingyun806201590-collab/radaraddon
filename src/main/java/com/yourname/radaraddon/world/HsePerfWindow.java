package com.yourname.radaraddon.world;

import java.util.Arrays;
import java.util.Locale;

/** Bounded owner-thread observation window. No per-sample allocation or world access. */
public final class HsePerfWindow {
    private final long[] durations;
    private final long[][] events;
    private final long[] pending=new long[4];
    private int cursor,size;
    public HsePerfWindow(int capacity) {
        if(capacity<1) throw new IllegalArgumentException("capacity");
        durations=new long[capacity];
        events=new long[4][capacity];
    }
    /** 0 join, 1 leave, 2 chunk load, 3 chunk unload. */
    public void event(int kind) { pending[kind]++; }
    public void sample(long ns) {
        durations[cursor]=Math.max(0,ns);
        for(int i=0;i<pending.length;i++){events[i][cursor]=pending[i];pending[i]=0;}
        cursor=(cursor+1)%durations.length;
        size=Math.min(durations.length,size+1);
    }
    public void discardPending(){Arrays.fill(pending,0);}
    public void clear(){cursor=size=0;discardPending();}
    /** n,p95,p99,max,over50ms,join,leave,load,unload. Nanoseconds for timings. */
    public long[] snapshot(){
        long[] out=new long[9];
        out[0]=size;
        if(size==0)return out;
        long[] sorted=Arrays.copyOf(durations,size);
        Arrays.sort(sorted);
        out[1]=sorted[(int)Math.ceil(size*.95)-1];
        out[2]=sorted[(int)Math.ceil(size*.99)-1];
        out[3]=sorted[size-1];
        for(int i=0;i<size;i++){
            if(durations[i]>50_000_000L)out[4]++;
            for(int k=0;k<4;k++)out[5+k]+=events[k][i];
        }
        return out;
    }
    public String report(){
        long[] s=snapshot();
        return String.format(Locale.ROOT,"n=%d p95=%.3fms p99=%.3fms max=%.3fms >50ms=%d; joins=%d leaves=%d chunk loads=%d unloads=%d",
            s[0],s[1]/1e6,s[2]/1e6,s[3]/1e6,s[4],s[5],s[6],s[7],s[8]);
    }
}
