package flightperf.trace;

import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.util.*;

/** Test-only bounded provenance. No queue, terrain result or missile state is modified. */
public final class FlightHeightTrace {
    private static final boolean REQUESTED="1".equals(System.getenv("FLIGHT_TRACE"));
    private static final boolean TICK20="tick20".equals(System.getenv("FLIGHT_PREFETCH_MODE"));
    private static final java.lang.management.ThreadMXBean CPU=ManagementFactory.getThreadMXBean();
    private static final com.sun.management.ThreadMXBean ALLOC=CPU instanceof com.sun.management.ThreadMXBean a?a:null;
    private static final Object LOCK=new Object();
    private static final int SOURCES=4,BUCKETS=256,WIDTH=8,MAX_TAGS=4096,MAX_JOBS=20000;
    private static final String[] NAMES={"other_or_unscoped","campaign_explicit","campaign_main_query","other_query"};
    // requests, horizontal length*1000, returned accepted, enqueue visits, new, existing/pending, rejected, failed request
    private static final long[] COUNTS=new long[BUCKETS*SOURCES*WIDTH];
    private static final IdentityHashMap<Object,Tag> TAGS=new IdentityHashMap<>();
    private static final ArrayList<Job> JOBS=new ArrayList<>();
    private static final ThreadLocal<Request> CURRENT=new ThreadLocal<>();
    private static final ThreadLocal<Boolean> MAIN=new ThreadLocal<>();
    private static volatile boolean enabled,finished;
    private static volatile int flight;
    private static long tagDrops,rowDrops,missingTags,offerFailed,offers,active,openRequests,openOffers,hookNs,invalidLengths;
    private FlightHeightTrace() {}
    public static String prefetchMode(){return TICK20?"tick20":"legacy80";}
    public static double mainScale(int source){return source==2&&TICK20?0.25:1.0;}

    public static void phase(int tick){synchronized(LOCK){flight=tick;if(REQUESTED&&!finished&&tick>=160)enabled=true;}}
    public static boolean enterMain(){if(!enabled)return false;boolean previous=Boolean.TRUE.equals(MAIN.get());MAIN.set(true);return previous;}
    public static void exitMain(boolean previous){if(previous)MAIN.set(true);else MAIN.remove();}
    public static int querySource(){return Boolean.TRUE.equals(MAIN.get())?2:3;}
    private static int offset(int tick,int source){return (Math.min(BUCKETS-1,Math.max(0,tick/20))*SOURCES+source)*WIDTH;}
    private static long cpu(){return CPU.isCurrentThreadCpuTimeSupported()&&CPU.isThreadCpuTimeEnabled()?CPU.getCurrentThreadCpuTime():-1;}
    private static long bytes(){return ALLOC!=null&&ALLOC.isThreadAllocatedMemorySupported()&&ALLOC.isThreadAllocatedMemoryEnabled()?ALLOC.getThreadAllocatedBytes(Thread.currentThread().getId()):-1;}
    private static long delta(long end,long start){return start<0||end<start?-1:end-start;}

    public static Request beginRequest(int source,double velocityX,double velocityZ){
        if(!enabled)return null;long before=System.nanoTime();
        Request request=new Request(CURRENT.get(),source,flight);
        double length=2.0*Math.hypot(velocityX,velocityZ);
        synchronized(LOCK){if(!enabled)return null;CURRENT.set(request);openRequests++;int o=offset(request.tick,source);COUNTS[o]++;if(Double.isFinite(length)&&length<=Long.MAX_VALUE/1000d)COUNTS[o+1]+=Math.round(length*1000);else invalidLengths++;hookNs+=System.nanoTime()-before;}
        return request;
    }
    public static void requestResult(Request request,int accepted){
        if(request==null)return;long before=System.nanoTime();request.completed=true;
        synchronized(LOCK){if(enabled){COUNTS[offset(request.tick,request.source)+2]+=accepted;hookNs+=System.nanoTime()-before;}}
    }
    public static void endRequest(Request request){
        if(request==null)return;long before=System.nanoTime();
        if(request.previous==null)CURRENT.remove();else CURRENT.set(request.previous);
        synchronized(LOCK){if(enabled){openRequests--;if(!request.completed)COUNTS[offset(request.tick,request.source)+7]++;hookNs+=System.nanoTime()-before;}}
    }
    public static void enqueueResult(int result){
        if(!enabled)return;long before=System.nanoTime();Request r=CURRENT.get();int source=r==null?0:r.source;
        synchronized(LOCK){if(enabled){int o=offset(flight,source);COUNTS[o+3]++;COUNTS[o+(result>0?4:result==0?5:6)]++;hookNs+=System.nanoTime()-before;}}
    }
    // Register before the real offer: a worker may consume the job before offer returns.
    public static void offering(Object job){
        if(!enabled)return;long before=System.nanoTime();Request r=CURRENT.get();
        synchronized(LOCK){if(enabled){openOffers++;if(TAGS.size()>=MAX_TAGS)tagDrops++;else TAGS.put(job,new Tag(r==null?0:r.source,flight,System.nanoTime()));hookNs+=System.nanoTime()-before;}}
    }
    public static void offered(Object job,boolean accepted){
        if(!enabled)return;long before=System.nanoTime();
        synchronized(LOCK){if(enabled){openOffers--;if(accepted)offers++;else{offerFailed++;TAGS.remove(job);}hookNs+=System.nanoTime()-before;}}
    }
    public static Work beginWork(Object job){
        if(!enabled)return null;long before=System.nanoTime();Tag tag;
        synchronized(LOCK){if(!enabled)return null;tag=TAGS.remove(job);if(tag==null){missingTags++;tag=new Tag(0,-1,-1);}active++;hookNs+=System.nanoTime()-before;}
        return new Work(tag,flight,System.nanoTime(),cpu(),bytes());
    }
    public static void endWork(Work work,int outcome){
        if(work==null||!enabled)return;long before=System.nanoTime(),c=cpu(),b=bytes();
        synchronized(LOCK){if(enabled){active--;if(JOBS.size()<MAX_JOBS)JOBS.add(new Job(work.tag.source,work.tag.tick,work.tick,flight,work.start,before,delta(c,work.cpu),delta(b,work.bytes),work.tag.ns<0?-1:work.start-work.tag.ns,outcome));else rowDrops++;hookNs+=System.nanoTime()-before;}}
    }
    public static void finish(Path output)throws Exception{
        long[] counters;List<Job> jobs;String health;
        synchronized(LOCK){if(finished)return;enabled=false;finished=true;counters=COUNTS.clone();jobs=new ArrayList<>(JOBS);
            health="prefetchMode="+prefetchMode()+"\ntagDrops="+tagDrops+"\nrowDrops="+rowDrops+"\nmissingTags="+missingTags+"\noffers="+offers+"\nofferFailed="+offerFailed+"\nunfinishedOrCancelledTags="+TAGS.size()+"\nactiveAtFinish="+active+"\nopenRequestsAtFinish="+openRequests+"\nopenOffersAtFinish="+openOffers+"\nhookMeasuredNs="+hookNs+"\ninvalidLengths="+invalidLengths+"\n";
            TAGS.clear();JOBS.clear();}
        int requestRows=0;
        try(var out=Files.newBufferedWriter(output.resolve("height-origins.csv"))){
            out.write("bucketStart,source,requests,horizontalLengthMilliBlocks,returnedAccepted,enqueueVisits,newJobs,existingOrPending,rejected,failedRequests\n");
            for(int bucket=0;bucket<BUCKETS;bucket++)for(int source=0;source<SOURCES;source++){int o=(bucket*SOURCES+source)*WIDTH;boolean any=false;for(int k=0;k<WIDTH;k++)any|=counters[o+k]!=0;if(!any)continue;requestRows++;out.write(bucket*20+","+NAMES[source]);for(int k=0;k<WIDTH;k++)out.write(","+counters[o+k]);out.write("\n");}}
        try(var out=Files.newBufferedWriter(output.resolve("height-jobs.csv"))){
            out.write("source,enqueueTick,startTick,endTick,startNs,endNs,cpuNs,allocatedBytes,queueNs,outcome\n");
            for(Job j:jobs)out.write(NAMES[j.source]+","+j.enqueueTick+","+j.startTick+","+j.endTick+","+j.start+","+j.end+","+j.cpu+","+j.bytes+","+j.queue+","+j.outcome+"\n");}
        Files.writeString(output.resolve("height-health.txt"),health+"completedRows="+jobs.size()+"\nrequestRows="+requestRows+"\nmaxWindowTickExclusive="+((BUCKETS-1)*20)+"\nNote=last request bucket is overflow, not a regular 20-tick bucket. Worker intervals may cross tick windows; use start/end bounds. Unfinished tags include cancellations. hookMeasuredNs excludes main-context operations and work-start counter reads.\n");
    }
    public static final class Request {final Request previous;final int source,tick;boolean completed;Request(Request previous,int source,int tick){this.previous=previous;this.source=source;this.tick=tick;}}
    private record Tag(int source,int tick,long ns){}
    public static final class Work {final Tag tag;final int tick;final long start,cpu,bytes;Work(Tag tag,int tick,long start,long cpu,long bytes){this.tag=tag;this.tick=tick;this.start=start;this.cpu=cpu;this.bytes=bytes;}}
    private record Job(int source,int enqueueTick,int startTick,int endTick,long start,long end,long cpu,long bytes,long queue,int outcome){}
}
