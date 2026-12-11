package flightperf.trace;

import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Diagnostic companion only. No game values are changed; disabled methods return before clocks/ThreadLocal. */
public final class FlightTrace {
    private static final java.lang.management.ThreadMXBean CPU=ManagementFactory.getThreadMXBean();
    private static final com.sun.management.ThreadMXBean ALLOC=CPU instanceof com.sun.management.ThreadMXBean a?a:null;
    private static final ArrayBlockingQueue<FlightTraceBatch> QUEUE=new ArrayBlockingQueue<>(512);
    private static final ConcurrentHashMap<Long,FlightTraceState> STATES=new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long,String> NAMES=new ConcurrentHashMap<>();
    private static final ThreadLocal<FlightTraceState> LOCAL=ThreadLocal.withInitial(()->{
        Thread thread=Thread.currentThread();var state=new FlightTraceState();
        STATES.put(thread.getId(),state);NAMES.put(thread.getId(),thread.getName());return state;
    });
    private static final AtomicLong FAILURES=new AtomicLong();
    private static final boolean REQUESTED="1".equals(System.getenv("FLIGHT_TRACE"));
    private static volatile boolean enabled,ending;
    private static volatile int flight;
    private static Thread writer;
    private static Path output;
    private static long anchorNs;
    private static String anchorUtc;
    private FlightTrace() {}
    private static long cpu() { return CPU.isCurrentThreadCpuTimeSupported()&&CPU.isThreadCpuTimeEnabled()?CPU.getCurrentThreadCpuTime():-1; }
    private static long allocated() { return ALLOC!=null&&ALLOC.isThreadAllocatedMemorySupported()&&ALLOC.isThreadAllocatedMemoryEnabled()?ALLOC.getThreadAllocatedBytes(Thread.currentThread().getId()):-1; }

    public static void phase(int tick) {
        flight=tick;
        if(!REQUESTED || writer!=null || tick<160)return;
        try {
            output=Path.of(System.getProperty("transition.out"));
            if(CPU.isThreadCpuTimeSupported()&&!CPU.isThreadCpuTimeEnabled())CPU.setThreadCpuTimeEnabled(true);
            if(ALLOC!=null&&ALLOC.isThreadAllocatedMemorySupported())ALLOC.setThreadAllocatedMemoryEnabled(true);
            anchorNs=System.nanoTime();anchorUtc=java.time.Instant.now().toString();
            writer=new Thread(FlightTrace::write,"flight-trace-writer");writer.setDaemon(true);enabled=true;writer.start();
        } catch(Throwable failure) { FAILURES.incrementAndGet();enabled=false; }
    }
    public static void enter(int id) {
        if(!enabled)return;
        try {
            long before=System.nanoTime();var state=LOCAL.get();long c=cpu(),b=allocated(),now=System.nanoTime();
            synchronized(state) {
            if(!enabled)return;
            boolean root=TraceRoots.isRoot(id);
            if(root && state.start!=0) {
                if(state.depth!=0||state.suppressed!=0)state.abandon(now,c,b);
                publish(state,now,Thread.currentThread().getId());
            }
            state.enter(id,now,c,b,root,flight);state.probeNs+=System.nanoTime()-before;
            }
        }catch(Throwable failure){FAILURES.incrementAndGet();}
    }
    public static void exit(int id) {
        if(!enabled)return;
        try {
            long before=System.nanoTime();var state=LOCAL.get();long c=cpu(),b=allocated(),now=System.nanoTime();
            synchronized(state) {
            if(!enabled)return;
            boolean empty;
            if(TraceRoots.isRoot(id)&&state.suppressed>0) {state.abandon(now,c,b);empty=true;}
            else empty=state.exit(id,now,c,b);
            state.probeNs+=System.nanoTime()-before;
            if(empty && (TraceRoots.isRoot(id)||now-state.start>=250_000_000L))publish(state,now,Thread.currentThread().getId());
            }
        }catch(Throwable failure){FAILURES.incrementAndGet();}
    }
    private static void publish(FlightTraceState state,long now,long tid) {
        long begin=System.nanoTime();
        if(QUEUE.remainingCapacity()==0) {state.dropped++;state.discardAndReset();state.publishNs+=System.nanoTime()-begin;return;}
        long seq=state.sequence,start=state.start,probe=state.probeNs;
        int first=state.firstFlight;boolean partial=state.partial;
        var batch=new FlightTraceBatch(tid,seq,first,flight,start,now,probe,partial,state.dropped,state.errors,state.copyAndReset());
        if(!QUEUE.offer(batch))state.dropped++;
        state.publishNs+=System.nanoTime()-begin;
    }
    private static void write() {
        long written=0,rows=0,lastThreads=0,systemSamples=0,systemUnsupported=0;
        long[] writerWall=new long[4],writerCpu=new long[4];
        try(var out=Files.newBufferedWriter(output.resolve("trace-stages.csv"));
            var threads=Files.newBufferedWriter(output.resolve("trace-threads.csv"));
            var system=Files.newBufferedWriter(output.resolve("trace-system.csv"))) {
            out.write("thread,sequence,flightStart,flightEnd,startNs,endNs,hookProbeNs,partial,dropped,errors,stage,calls,inclusiveWallNs,exclusiveWallNs,inclusiveCpuNs,exclusiveCpuNs,inclusiveBytes,exclusiveBytes,maxWallNs,aborted,abortedInclusiveWallNs,abortedInclusiveCpuNs,abortedInclusiveBytes\n");
            threads.write("ns,thread,name,cpuNs,allocatedBytes,state\n");
            system.write("ns,processCpuNs,processCpuLoad,systemCpuLoad,heapUsedBytes,heapCommittedBytes,physicalFreeBytes\n");
            while(!ending || !QUEUE.isEmpty()) {
                long partWall=System.nanoTime(),partCpu=cpu();
                FlightTraceBatch batch=QUEUE.poll(50,TimeUnit.MILLISECONDS);
                writerCost(writerWall,writerCpu,0,partWall,partCpu);
                partWall=System.nanoTime();partCpu=cpu();
                if(batch!=null) {
                    long[] v=batch.values();
                    for(int id=0;id<FlightTraceState.LIMIT;id++) {
                        int o=id*FlightTraceState.WIDTH;if(v[o]==0&&v[o+8]==0)continue;
                        StringBuilder line=new StringBuilder(240);
                        line.append(batch.thread()).append(',').append(batch.sequence()).append(',').append(batch.firstFlight()).append(',').append(batch.lastFlight()).append(',').append(batch.start()).append(',').append(batch.end()).append(',').append(batch.probeNs()).append(',').append(batch.partial()).append(',').append(batch.dropped()).append(',').append(batch.errors()).append(',').append(id);
                        for(int k=0;k<FlightTraceState.WIDTH;k++)line.append(',').append(v[o+k]);line.append('\n');
                        out.append(line);written+=line.length();rows++;
                    }
                }
                writerCost(writerWall,writerCpu,1,partWall,partCpu);
                long now=System.nanoTime();
                if(now-lastThreads>=250_000_000L) {
                    lastThreads=now;
                    partWall=System.nanoTime();partCpu=cpu();
                    var os=ManagementFactory.getOperatingSystemMXBean();var runtime=Runtime.getRuntime();
                    if(os instanceof com.sun.management.OperatingSystemMXBean metrics) {
                        // Windows process-load PDH queries are expensive. Derive utilization offline
                        // from cumulative process CPU / wall deltas; unavailable load fields stay -1.
                        system.write(now+","+metrics.getProcessCpuTime()+",-1,-1,"+(runtime.totalMemory()-runtime.freeMemory())+","+runtime.totalMemory()+","+metrics.getFreeMemorySize()+"\n");
                    } else {
                        systemUnsupported++;
                        system.write(now+",-1,-1,-1,"+(runtime.totalMemory()-runtime.freeMemory())+","+runtime.totalMemory()+",-1\n");
                    }
                    systemSamples++;
                    writerCost(writerWall,writerCpu,2,partWall,partCpu);
                    partWall=System.nanoTime();partCpu=cpu();
                    long[] ids=CPU.getAllThreadIds();var info=CPU.getThreadInfo(ids,0);
                    for(int i=0;i<ids.length;i++)if(info[i]!=null) {
                        long c=CPU.isThreadCpuTimeEnabled()?CPU.getThreadCpuTime(ids[i]):-1;
                        long b=ALLOC!=null&&ALLOC.isThreadAllocatedMemoryEnabled()?ALLOC.getThreadAllocatedBytes(ids[i]):-1;
                        threads.write(now+","+ids[i]+",\""+info[i].getThreadName().replace("\"","\"\"")+"\","+c+","+b+","+info[i].getThreadState()+"\n");
                    }
                    writerCost(writerWall,writerCpu,3,partWall,partCpu);
                }
            }
        }catch(Throwable failure){FAILURES.incrementAndGet();enabled=false;System.err.println("[FlightTrace] writer failed: "+failure);}
        finally {
            try {
                StringBuilder summary=new StringBuilder("anchorStartNs="+anchorNs+"\nanchorStartUtc="+anchorUtc+"\nanchorEndNs="+System.nanoTime()+"\nanchorEndUtc="+java.time.Instant.now()+"\nrows="+rows+"\nformattedChars="+written+"\nfailures="+FAILURES.get()+"\nqueueRemaining="+QUEUE.size()+"\nwriterCpuNs="+cpu()+"\nwriterAllocatedBytes="+allocated()+"\n");
                summary.append("systemSamples=").append(systemSamples).append("\nsystemUnsupported=").append(systemUnsupported).append("\ncpuLoadSampling=disabled-expensive-native-query\n");
                String[] parts={"Poll","Format","System","Threads"};
                for(int i=0;i<parts.length;i++)summary.append("writer").append(parts[i]).append("WallNs=").append(writerWall[i]).append("\nwriter").append(parts[i]).append("CpuNs=").append(writerCpu[i]).append('\n');
                for(var e:STATES.entrySet()) {var s=e.getValue();synchronized(s){summary.append("thread=").append(e.getKey()).append(" name=").append(NAMES.get(e.getKey())).append(" open=").append(s.depth).append(" suppressed=").append(s.suppressed).append(" unflushedWindowStart=").append(s.start).append(" publishNs=").append(s.publishNs).append(" dropped=").append(s.dropped).append(" errors=").append(s.errors).append('\n');}}
                Files.writeString(output.resolve("trace-summary.txt"),summary);
            }catch(Throwable ignored){FAILURES.incrementAndGet();}
        }
    }
    private static void writerCost(long[] wall,long[] cpuCosts,int part,long beforeWall,long beforeCpu) {
        long afterCpu=cpu();
        wall[part]+=System.nanoTime()-beforeWall;
        cpuCosts[part]=cpuCosts[part]<0||beforeCpu<0||afterCpu<beforeCpu?-1:cpuCosts[part]+afterCpu-beforeCpu;
    }
    public static void finish() {
        if(writer==null)return;
        enabled=false;
        for(var entry:STATES.entrySet()) {var state=entry.getValue();synchronized(state) {
            if(state.start==0)continue;
            long now=System.nanoTime(),tid=entry.getKey();
            long c=CPU.isThreadCpuTimeEnabled()?CPU.getThreadCpuTime(tid):-1;
            long b=ALLOC!=null&&ALLOC.isThreadAllocatedMemoryEnabled()?ALLOC.getThreadAllocatedBytes(tid):-1;
            state.abandon(now,c,b);publish(state,now,tid);
        }}
        ending=true;
        try {writer.join(5000);Files.writeString(output.resolve("trace-finish.txt"),"writerAlive="+writer.isAlive()+"\nfailures="+FAILURES.get()+"\nqueueRemaining="+QUEUE.size()+"\n");}
        catch(Throwable failure){FAILURES.incrementAndGet();}
    }
}
