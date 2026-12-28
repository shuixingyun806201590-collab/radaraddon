package com.yourname.radaraddon.world;

import java.lang.management.ManagementFactory;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One process-local budget for optional producers. The server owns the controller.
 * Other threads read the published band or charge the same half-second allowance.
 * Never wait here. A reservation is an admission estimate, not a JVM heap limit.
 */
public final class BackgroundBudget {
    public static final BackgroundBudget LIVE = new BackgroundBudget();
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableBackgroundBudget");
    private static final long MB=1L<<20, PERIOD=500_000_000L;
    private final AtomicLong left=new AtomicLong();
    private volatile int band;
    private volatile boolean reserve;
    private long previous, before=-1, next, relax, logAt, retryCounterAt;
    private int busy, rate, squeezed;
    private boolean noCounter;
    private com.sun.management.ThreadMXBean counter;

    public int band() { return band; }
    public int rateMiB() { return rate; }
    public long remainingKiB() { return left.get()>>10; }

    private long allocated() {
        try {
            if (counter == null) counter=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
            if (counter.isThreadAllocatedMemorySupported() && counter.isThreadAllocatedMemoryEnabled())
                return counter.getTotalThreadAllocatedBytes();
        } catch (LinkageError | RuntimeException unavailable) {
            // Older runtimes: retain RAM, heap and frame-time pacing.
        }
        noCounter=true;
        return -1;
    }

    boolean sample(long now,int host,int timing,long used,long max) {
        if (OFF || (next!=0 && now-next<0)) return false;
        long bytes = -1;
        if (!noCounter && (retryCounterAt == 0 || now - retryCounterAt >= 0)) {
            long start = System.nanoTime();
            bytes = allocated();
            // Cold initialization or a GC stall is not evidence of an unsupported counter.
            retryCounterAt = System.nanoTime() - start > 3_000_000L ? now + 30_000_000_000L : 0;
        }
        update(now,host,timing,used,max,bytes);
        if (logAt!=0 && now-logAt<0) return false;
        logAt=now+10_000_000_000L;
        return band>0;
    }

    void update(long now,int host,int timing,long used,long max,long bytes) {
        long dt=now-previous;
        rate=previous!=0 && dt>0 && before>=0 && bytes>=before
            ? (int)Math.min(100000,(bytes-before)*(1e9/MB)/dt) : -1;
        previous=now; before=bytes; next=now+PERIOD;
        long free=Math.max(0,max-used);
        // Enough allocation headroom for about three seconds. Ignore a lone young-gen peak.
        boolean burst=rate>Math.min(1000,Math.max(320,(max>>20)/12))
                && (timing>0 || max>0 && used>max*.70);
        boolean tight=max>0 && free<Math.max(max/12,Math.min(max/4,Math.max(0,rate)*MB*3L));
        busy=Math.max(0,Math.min(6,busy+(burst||tight?1:-2)));
        int want=host>=2 && (timing>0 || tight || busy>=2) || busy>=3 && tight ? 2
                : host>0 || busy>=2 || timing>=2 ? 1 : 0;
        // The integrated host can exhaust a small heap even with ample Windows commit.
        // Require four consecutive samples with <2s of headroom and corroborating load.
        // Never change the client emergency signal, view distance or requested tile admission.
        boolean holding = squeezed == 4;
        // A sampling gap cannot trigger protection or prove recovery on its own.
        boolean validRate = dt > 0 && dt <= 2 * PERIOD && rate > 0;
        boolean tightHeap = host > 0 && timing > 0 && max > 0 && used >= max * (holding ? .92 : .95)
                && (validRate ? free < rate * MB * (holding ? 3 : 2) : holding);
        squeezed = tightHeap ? Math.min(4, squeezed + 1) : 0;
        reserve = host >= 3 || squeezed == 4;
        if (reserve) want = 2;
        if (want>=band) {
            band=want;
            relax=now+3_000_000_000L;
        } else if (dt>2*PERIOD || now-relax>=0) {
            // Don't interpret a frozen tick as three healthy seconds.
            if(dt<=2*PERIOD) band--;
            relax=now+3_000_000_000L;
        }
        // Reserve 16, otherwise 48 or 160 MiB/s across all dimensions. No idle credit.
        left.set(reserve ? 8*MB : band==2 ? 24*MB : band==1 ? 80*MB : 0);
    }

    public boolean admit(long cost) {
        if (band==0 || cost<=0) return true;
        long available=left.get();
        return available>=cost && left.compareAndSet(available,available-cost);
    }

    // Called on the detached planner after a slice. Other producers see its
    // actual allocations. Return unserved bytes for cooperative planner pacing.
    public long charge(long cost) {
        if (band==0 || cost<=0) return 0;
        long available=left.get(), take=Math.min(cost,available);
        return left.compareAndSet(available,available-take) ? cost-take : cost;
    }

    public int farJobs(int normal) {
        return band==0 ? normal : Math.min(normal,reserve?24:band==2?96:256);
    }
    public int cacheLimit(int usual) {
        return reserve ? usual/4 : band==2 ? usual/2 : band==1 ? usual*3/4 : usual;
    }
    public void reset() {
        reserve=false;
        band=busy=rate=squeezed=0;
        previous=next=relax=logAt=retryCounterAt=0; before=-1;
        left.set(0);
    }
}
