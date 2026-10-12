package com.yourname.radaraddon.munition.runtime;

import java.util.Arrays;

/** Bounded diagnostic histogram; sort only on an operator request. */
public final class MunitionTiming {
    private final long[] values = new long[1200];
    private int cursor, size;
    public void add(long nanos) { values[cursor]=Math.max(0,nanos); cursor=(cursor+1)%values.length; size=Math.min(values.length,size+1); }
    public void clear() { cursor=size=0; }
    public double percentile(double fraction) {
        if(size==0)return 0;
        long[] copy=Arrays.copyOf(values,size); Arrays.sort(copy);
        return copy[Math.min(size-1,(int)Math.ceil(size*fraction)-1)]/1_000_000.0;
    }
    public int size() { return size; }
}
