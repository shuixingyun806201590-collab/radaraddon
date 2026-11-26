package com.yourname.radaraddon.world;

/** Server-thread-only counters. No chunk requests, timing calls, allocations or stack traces per read. */
public final class EntityChunkReadStats {
    private long create, lookup, current, peak, affectedTicks, ticks;
    public void record(boolean mayCreate) {
        if(mayCreate) create++; else lookup++;
        current++;
        peak=Math.max(peak,current);
    }
    public void nextTick() {
        if(current>0) affectedTicks++;
        ticks++;
        current=0;
    }
    public void clear() {create=lookup=current=peak=affectedTicks=ticks=0;}
    public String report() {
        return "strict scope missing FULL reads: create="+create+", lookup="+lookup+
            ", current tick="+current+", peak/tick="+peak+
            ", affected completed intervals="+affectedTicks+"/"+ticks+
            " (attempts, not unique chunks or measured waits)";
    }
}
