package com.yourname.radaraddon.dhground.client;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.LockSupport;

/** Manual trace only: bounded per-second allocated-byte deltas, no render-thread sampling. */
final class DhGroundAllocationTrace {
    private static final boolean ENABLED = !Boolean.getBoolean("radar.farmesh.trace.noAllocations");
    private static final int MAX_WINDOWS=600, TOP=10;
    private static final long PERIOD=1_000_000_000L;
    private final long origin;
    private final ConcurrentLinkedQueue<String> windows=new ConcurrentLinkedQueue<>();
    private volatile boolean active;
    private volatile String status="not started";
    private volatile long maxCaptureNs;
    private volatile int captures;
    private Thread worker;
    DhGroundAllocationTrace(long origin) { this.origin=origin; }
    void start() {
        if(worker!=null) return;
        if(!ENABLED) { status="disabled"; return; }
        active=true;
        worker=new Thread(this::run,"radaraddon-farmesh-allocation-trace");
        worker.setDaemon(true);
        worker.setPriority(Thread.MIN_PRIORITY);
        worker.start();
    }
    void stop() { active=false; if(worker!=null) LockSupport.unpark(worker); }
    private record Rate(long id,long bytes) {}
    private void run() {
        try {
            if(!(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean)
                    || !bean.isThreadAllocatedMemorySupported() || !bean.isThreadAllocatedMemoryEnabled()) {
                status="allocation counter unsupported or disabled (not changed)";
                return;
            }
            status="active";
            Map<Long,Long> previous=new HashMap<>();
            long last=0;
            for(int w=0;active && w<=MAX_WINDOWS;w++) {
                long now=System.nanoTime();
                long[] ids=bean.getAllThreadIds(), bytes=bean.getThreadAllocatedBytes(ids);
                Map<Long,Long> next=new HashMap<>();
                List<Rate> rates=new ArrayList<>();
                long total=0;
                for(int i=0;i<ids.length;i++) {
                    if(bytes[i]<0) continue;
                    Long old=previous.get(ids[i]);
                    next.put(ids[i],bytes[i]);
                    if(old==null || bytes[i]<old || ids[i]==Thread.currentThread().getId()) continue;
                    long delta=bytes[i]-old;
                    total+=delta;
                    if(delta>0) rates.add(new Rate(ids[i],delta));
                }
                if(last!=0 && active) {
                    rates.sort(Comparator.comparingLong(Rate::bytes).reversed());
                    int n=Math.min(TOP,rates.size());
                    long[] topIds=new long[n];
                    for(int i=0;i<n;i++) topIds[i]=rates.get(i).id();
                    ThreadInfo[] meta=bean.getThreadInfo(topIds,0);
                    double seconds=(now-last)/1e9;
                    StringBuilder b=new StringBuilder(String.format(Locale.ROOT,"t=%.3fs span=%.3fs observed_total=%.2f MB/s%n",(now-origin)/1e9,seconds,total/1e6/seconds));
                    for(int i=0;i<n;i++) {
                        String name=meta[i]==null?"terminated":meta[i].getThreadName();
                        name=name.replaceAll("[\\r\\n\\t]"," ");
                        if(name.length()>120) name=name.substring(0,120);
                        b.append(String.format(Locale.ROOT,"  %s %.2f MB/s%n",name,rates.get(i).bytes()/1e6/seconds));
                    }
                    if(active) windows.add(b.toString());
                }
                previous=next; last=now;
                maxCaptureNs=Math.max(maxCaptureNs,System.nanoTime()-now);
                captures++;
                if(w<MAX_WINDOWS) {
                    // No rapid resampling on a spurious wakeup or interrupt.
                    long deadline=System.nanoTime()+PERIOD;
                    long remaining;
                    while(active && (remaining=deadline-System.nanoTime())>0) {
                        LockSupport.parkNanos(remaining);
                        if(Thread.interrupted()) { active=false; break; }
                    }
                }
            }
            status="stopped or window cap reached";
        } catch(RuntimeException | LinkageError ex) { status="allocation inspection unavailable: "+ex.getClass().getSimpleName(); }
    }
    String report() {
        StringBuilder b=new StringBuilder("\n== Manual trace thread allocations (decimal MB/s) ==\n");
        b.append(status).append("; captures ").append(captures).append("; max capture ms ").append(maxCaptureNs/1e6).append("; top 10 per window; max 600 windows; excludes sampler itself and threads without two valid samples. Not GC causality. Names may need redaction before sharing.\n");
        for(String s:windows) b.append(s);
        return b.toString();
    }
}
