package com.yourname.radaraddon.dhground.client;

import java.util.Locale;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.LockSupport;

/** Opt-in observational sampler; only takes stacks after a sky-to-sky interval
 * exceeds 80ms. Bounded to 256 samples, 24 frames per stack. No render-thread join.
 * Thread.getStackTrace can perturb timings; compare ordinary traces separately.
 */
final class DhGroundStallSampler {
    static final long THRESHOLD=80_000_000L, MAX_INTERVAL=2_000_000_000L, PERIOD=30_000_000L;
    static final int LIMIT=256, DEPTH=24, PER_INTERVAL=12, ATTEMPT_LIMIT=512;
    private static final long EXPENSIVE_CAPTURE=5_000_000L, BACKOFF=250_000_000L;
    // Lock-owner evidence defaults on inside the opt-in stack trace; no all-thread dumps.
    private static final boolean LOCK_OWNER=Boolean.parseBoolean(System.getProperty("radar.farmesh.trace.lockOwner", "true"));
    private final Thread target;
    private long ownerFrame=Long.MIN_VALUE, candidateAt;
    private int candidateDumps;
    private static final int MAX_DUMPS=8, MAX_THREADS=16;
    private static final long DUMP_INTERVAL=1_000_000_000L;
    private final long origin;
    private final ConcurrentLinkedQueue<String> samples=new ConcurrentLinkedQueue<>();
    private volatile long sky;
    private volatile boolean active;
    private volatile int attempts, discarded, expensive;
    private volatile long maxCaptureNs;
    private Thread worker;
    DhGroundStallSampler(Thread target,long origin) { this.target=target; this.origin=origin; }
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
    void boundary(long t) { sky=t; }
    void stop() { active=false; if(worker!=null) LockSupport.unpark(worker); }
    private void run() {
        int n=0, perInterval=0;
        long interval=0, retryAt=0;
        while(active && n<LIMIT && attempts<ATTEMPT_LIMIT) {
            long s=sky,t=System.nanoTime();
            if(s!=interval) { interval=s; perInterval=0; }
            if(mayCapture(s,t,n,attempts,perInterval,retryAt)) {
                attempts++;
                perInterval++;
                Thread.State state=target.getState();
                StackTraceElement[] stack=target.getStackTrace();
                long end=System.nanoTime();
                String owner="";
                if(LOCK_OWNER && active && sky==s && state==Thread.State.WAITING && ownerFrame!=s && end-t<EXPENSIVE_CAPTURE && isDhReadLock(stack)) {
                    ownerFrame=s;
                    owner=ownerEvidence(target);
                    end=System.nanoTime();
                    if(active && sky==s && end-t<EXPENSIVE_CAPTURE && candidateDumps<MAX_DUMPS && (candidateAt==0 || end-candidateAt>=DUMP_INTERVAL)) {
                        candidateAt=end; candidateDumps++;
                        owner+=candidateEvidence();
                        end=System.nanoTime();
                    }
                }
                long cost=end-t;
                maxCaptureNs=Math.max(maxCaptureNs,cost);
                if(cost>=EXPENSIVE_CAPTURE) { expensive++; retryAt=end+BACKOFF; }
                if(active && sky==s && end-s<MAX_INTERVAL) {
                    StringBuilder b=new StringBuilder(String.format(Locale.ROOT,
                        "sample t=%.3fs frame_start=%.3fs elapsed=%.1fms capture=%.1fms state=%s%n",
                        (t-origin)/1e9,(s-origin)/1e9,(t-s)/1e6,(end-t)/1e6,state));
                    for(int i=0;i<Math.min(DEPTH,stack.length);i++) b.append("  at ").append(stack[i]).append('\n');
                    b.append(owner);
                    samples.add(b.toString());
                    n++;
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
    static boolean dhCandidate(String name) {
        String n=name.toLowerCase(Locale.ROOT);
        return n.startsWith("dh-") || n.contains("distanthorizons") || n.contains("radaraddon-far-mesh-dh-data");
    }
    private static String candidateEvidence() {
        try {
            ThreadMXBean bean=ManagementFactory.getThreadMXBean();
            long[] ids=bean.getAllThreadIds();
            ThreadInfo[] meta=bean.getThreadInfo(ids,0);
            long[] selected=new long[MAX_THREADS];
            int count=0, total=0;
            // Include the FarMesh reader first; cap DH worker stacks.
            for(int pass=0;pass<2;pass++) for(ThreadInfo info:meta) {
                if(info==null || !dhCandidate(info.getThreadName())) continue;
                boolean ours=info.getThreadName().contains("radaraddon-far-mesh-dh-data");
                if(ours!=(pass==0)) continue;
                total++;
                if(count<selected.length) selected[count++]=info.getThreadId();
            }
            StringBuilder out=new StringBuilder("  DH candidate stacks (non-atomic, not proof of ownership): ").append(count).append('/').append(total).append('\n');
            if(count==0) return out.toString();
            for(ThreadInfo info:bean.getThreadInfo(java.util.Arrays.copyOf(selected,count),DEPTH)) {
                if(info==null) continue;
                out.append("  candidate ").append(info.getThreadName()).append(" state=").append(info.getThreadState()).append('\n');
                for(var frame:info.getStackTrace()) out.append("    at ").append(frame).append('\n');
            }
            return out.toString();
        } catch(RuntimeException | LinkageError ex) { return "  DH candidate stacks unavailable\n"; }
    }
    String report() {
        StringBuilder b=new StringBuilder("\n== Optional slow-frame stacks (observational, not CPU percentages) ==\n");
        b.append("Captured ").append(samples.size()).append(" of at most ").append(LIMIT)
            .append("; threshold 80ms; intervals >=2s ignored; capture may perturb timings.\n");
        b.append("Optional DH lock-owner capture: ").append(LOCK_OWNER).append("; one attempt per interval, owner may be unavailable.\n");
        b.append("DH worker candidate dumps: ").append(candidateDumps).append("/").append(MAX_DUMPS).append("; max 16 threads per dump; 1s rate limit.\n");
        b.append("Attempts ").append(attempts).append('/').append(ATTEMPT_LIMIT)
            .append("; discarded ").append(discarded).append("; expensive captures ").append(expensive)
            .append("; max capture ms ").append(maxCaptureNs/1e6).append("; per interval limit ").append(PER_INTERVAL)
            .append("; expensive capture backoff 250ms. Snapshot may omit an in-flight capture.\n");
        for(String s:samples) b.append(s);
        return b.toString();
    }
}
