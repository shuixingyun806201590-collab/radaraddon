package com.yourname.radaraddon.dhground.client;

import java.util.Locale;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.LockSupport;

/** Trace worker: preserve the regular and late-stall budgets, plus a sparse,
 * separately capped sample of sustained moderate frames. No render-thread join.
 * Thread.getStackTrace can perturb timings; capture costs are reported.
 */
final class DhGroundStallSampler {
    static final long THRESHOLD=80_000_000L, MAX_INTERVAL=2_000_000_000L, PERIOD=30_000_000L;
    static final int LIMIT=256, DEPTH=24, PER_INTERVAL=1, ATTEMPT_LIMIT=512;
    private static final long EXPENSIVE_CAPTURE=5_000_000L;
    static long spacing(long cost) {
        return cost >= 25_000_000L ? 15_000_000_000L : cost >= EXPENSIVE_CAPTURE ? 3_000_000_000L : 300_000_000L;
    }
    // Lock-owner evidence defaults on inside the opt-in stack trace; no all-thread dumps.
    private static final boolean LOCK_OWNER=Boolean.parseBoolean(System.getProperty("radar.farmesh.trace.lockOwner", "true"));
    private final Thread target;
    private final boolean light;
    private long ownerFrame=Long.MIN_VALUE;
    private final long origin;
    private final ConcurrentLinkedQueue<String> samples=new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<String> lateSamples = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<String> steadySamples = new ConcurrentLinkedQueue<>();
    private volatile int lateAttempts, steadyAttempts;
    private volatile int slowScore;
    private static final boolean STEADY = !Boolean.getBoolean("radaraddon.disableSustainedStacks");
    private volatile long sky;

    // The ordinary stack budget can run out several minutes before the worst
    // stall. Keep a separate sparse window for late, long frames.
    static boolean lateDue(long elapsed, int captures, long sinceCapture) {
        return elapsed >= 350_000_000L && elapsed < 10_000_000_000L
                && captures < 3 && sinceCapture >= 500_000_000L;
    }
    private volatile boolean active;
    private volatile int attempts, discarded, expensive, gated;
    private volatile long maxCaptureNs;
    private Thread worker;
    DhGroundStallSampler(Thread target,long origin) { this(target,origin,false); }
    DhGroundStallSampler(Thread target,long origin,boolean light) {
        this.target=target; this.origin=origin; this.light=light;
    }

    static boolean lightBudget(long elapsed,int attempts,int perInterval) {
        return elapsed >= 100_000_000L && attempts < 64 && perInterval < 2;
    }
    static boolean eligible(long sky,long now,int n) {
        return sky!=0 && now-sky>=THRESHOLD && now-sky<MAX_INTERVAL && n<LIMIT;
    }
    static boolean mayCapture(long sky,long now,int n,int attempts,int perInterval,long retryAt) {
        return eligible(sky,now,n) && attempts<ATTEMPT_LIMIT && perInterval<PER_INTERVAL
            && (retryAt==0 || now-retryAt>=0);
    }
    void start() {
        if(worker!=null) return;
        active=true;
        worker=new Thread(this::run,"radaraddon-farmesh-stall-trace");
        worker.setDaemon(true);
        worker.setPriority(Thread.NORM_PRIORITY-1);
        worker.start();
    }
    void boundary(long t) { boundary(t, 0); }
    void boundary(long t, long flags) {
        long dt = t - sky;
        slowScore = sky == 0 || flags != 0 || dt <= 0 || dt >= THRESHOLD ? 0
                : Math.max(0, Math.min(6, slowScore + (dt >= 24_000_000L ? 1 : -1)));
        sky=t;
    }

    static boolean steadyDue(long age, int score, long since, int tries, boolean light) {
        return age >= 20_000_000L && age < THRESHOLD && score >= 3 && tries < (light ? 64 : 256)
                && since >= (light ? 4_000_000_000L : 1_500_000_000L);
    }
    void stop() { active=false; if(worker!=null) LockSupport.unpark(worker); }
    private void run() {
        int n=0, perInterval=0;
        long interval=0, retryAt=0;
        long lastLate=0, lastSteady=0, lastCapture=Long.MIN_VALUE;
        int lateInFrame=0;
        while(active && (!light || attempts<64)) {
            long s=sky,t=System.nanoTime();
            if(s!=interval) { interval=s; perInterval=lateInFrame=0; }
            // At most one capture per interval across all buckets. Never let
            // a late or sustained sample bypass the measured-cost cooldown.
            if (s==lastCapture || (retryAt!=0 && t-retryAt<0)) {
                LockSupport.parkNanos(PERIOD);
                continue;
            }
            boolean ordinary=(!light || lightBudget(t-s,attempts,perInterval)) && mayCapture(s,t,n,attempts,perInterval,retryAt);
            boolean late=!ordinary && !light && s!=0 && (retryAt==0 || t-retryAt>=0)
                    && (n>=LIMIT || attempts>=ATTEMPT_LIMIT || t-s>=MAX_INTERVAL || perInterval>=PER_INTERVAL)
                    && lateDue(t-s,lateInFrame,lastLate==0 ? Long.MAX_VALUE : t-lastLate);
            boolean steady = STEADY && !ordinary && !late && s != 0
                    && (retryAt == 0 || t - retryAt >= 0)
                    && steadyDue(t - s, slowScore, lastSteady == 0 ? Long.MAX_VALUE : t - lastSteady, steadyAttempts, light);
            if(ordinary || late || steady) {
                if (!com.yourname.radaraddon.debug.StallCaptureGate.enter(t,t-s)) {
                    gated++;
                    retryAt=t+500_000_000L;
                    lastCapture=s;
                    continue;
                }
                Thread.State state;
                StackTraceElement[] stack;
                long end;
                String owner="";
                try {
                    if (!active || sky!=s) continue;
                    if (steady) { steadyAttempts++; lastSteady=t; }
                    else if(late) { lateAttempts++; lateInFrame++; lastLate=t; }
                    else { attempts++; perInterval++; }
                    lastCapture=s;
                    state=target.getState();
                    stack=target.getStackTrace();
                    end=System.nanoTime();
                    if(!steady && !light && LOCK_OWNER && active && sky==s && state==Thread.State.WAITING && ownerFrame!=s && end-t<EXPENSIVE_CAPTURE && isDhReadLock(stack)) {
                        ownerFrame=s;
                        owner=ownerEvidence(target);
                        end=System.nanoTime();
                    }
                } finally { com.yourname.radaraddon.debug.StallCaptureGate.leave(t,System.nanoTime()); }
                long cost=end-t;
                maxCaptureNs=Math.max(maxCaptureNs,cost);
                if(cost>=EXPENSIVE_CAPTURE) expensive++;
                retryAt=end+spacing(cost);
                if(active && sky==s && end-s<(light?MAX_INTERVAL:10_000_000_000L)) {
                    StringBuilder b=new StringBuilder(String.format(Locale.ROOT,
                        "sample t=%.3fs frame_start=%.3fs elapsed=%.1fms capture=%.1fms state=%s%n",
                        (t-origin)/1e9,(s-origin)/1e9,(t-s)/1e6,(end-t)/1e6,state));
                    for(int i=0;i<Math.min(DEPTH,stack.length);i++) b.append("  at ").append(stack[i]).append('\n');
                    b.append(owner);
                    if (steady) {
                        if (steadySamples.size() >= 96) steadySamples.poll();
                        steadySamples.add(b.toString());
                    } else if(late) {
                        if(lateSamples.size()>=32) lateSamples.poll();
                        lateSamples.add(b.toString());
                    } else {
                        samples.add(b.toString());
                        n++;
                    }
                } else discarded++;
            }
            LockSupport.parkNanos(PERIOD);
        }
    }
    static boolean isDhReadLock(StackTraceElement[] stack) {
        boolean readLock=false, dhGrid=false;
        for (var e:stack) {
            if(e.getClassName().equals("java.util.concurrent.locks.ReentrantReadWriteLock$ReadLock") && e.getMethodName().equals("lock")) readLock=true;
            if(e.getClassName().startsWith("com.seibel.distanthorizons.") && e.getClassName().endsWith("MovableGridRingList")) dhGrid=true;
        }
        return readLock && dhGrid;
    }
    private static String ownerEvidence(Thread target) {
        try {
            ThreadMXBean bean=ManagementFactory.getThreadMXBean();
            ThreadInfo waiter=bean.getThreadInfo(target.getId(),DEPTH);
            if(waiter==null || !isDhReadLock(waiter.getStackTrace()) || waiter.getLockOwnerId()<0)
                return "  lock-owner: unavailable or wait changed\n";
            ThreadInfo owner=bean.getThreadInfo(waiter.getLockOwnerId(),DEPTH);
            if(owner==null) return "  lock-owner: no live thread info\n";
            ThreadInfo again=bean.getThreadInfo(target.getId(),0);
            if(again==null || again.getLockOwnerId()!=waiter.getLockOwnerId() || !java.util.Objects.equals(again.getLockInfo(),waiter.getLockInfo()))
                return "  lock-owner: wait changed during capture\n";
            StringBuilder b=new StringBuilder("  lock-owner candidate (non-atomic) state=").append(owner.getThreadState()).append('\n');
            for(var frame:owner.getStackTrace()) b.append("    at ").append(frame).append('\n');
            return b.toString();
        } catch(RuntimeException | LinkageError unavailable) {
            return "  lock-owner: inspection unavailable\n";
        }
    }
    String report() {
        StringBuilder b=new StringBuilder("\n== Optional slow-frame stacks (observational, not CPU percentages) ==\n");
        b.append("Captured ").append(samples.size()).append(" of at most ").append(light?64:LIMIT)
            .append("; threshold ").append(light?100:80).append("ms; shared stack guard below 1.5s; capture may perturb timings.\n");
        b.append("Optional DH lock-owner capture: ").append(!light && LOCK_OWNER).append("; one attempt per interval, owner may be unavailable.\n");
        b.append("Attempts ").append(attempts).append('/').append(light?64:ATTEMPT_LIMIT)
            .append("; pressure/busy gate skips ").append(gated).append("; discarded ").append(discarded).append("; expensive captures ").append(expensive)
            .append("; max capture ms ").append(maxCaptureNs/1e6).append("; per interval limit ").append(PER_INTERVAL)
            .append("; capture spacing 300ms, 3s or 15s by measured cost. Snapshot may omit an in-flight capture.\n");
        for(String s:samples) b.append(s);
        if(!light) {
            b.append("Long interval reserve, last 32 captures, attempts ").append(lateAttempts).append('\n');
            for(String s:lateSamples) b.append(s);
        }
        b.append("Sustained frame samples, last 96, attempts ").append(steadyAttempts)
                .append(", retained ").append(steadySamples.size())
                .append(". Triggered at 20–80ms after repeated >=24ms frames. Independent of the long-frame budget.\n");
        if (!steadySamples.isEmpty()) {
            var leaves = new java.util.HashMap<String,Integer>();
            StringBuilder detail = new StringBuilder();
            for (String sample : steadySamples) {
                int start = sample.indexOf("  at ");
                if (start >= 0) {
                    start += 5;
                    int end = sample.indexOf('(', start);
                    if (end > start) leaves.merge(sample.substring(start, end), 1, Integer::sum);
                }
                detail.append(sample);
            }
            b.append("Most frequent sampled top methods (counts only):\n");
            leaves.entrySet().stream().sorted(java.util.Map.Entry.<String,Integer>comparingByValue().reversed())
                    .limit(8).forEach(e -> b.append("  ").append(e.getValue()).append(' ').append(e.getKey()).append('\n'));
            b.append(detail);
        }
        return b.toString();
    }
}
