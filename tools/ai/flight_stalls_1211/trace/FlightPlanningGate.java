package flightperf.trace;

import java.nio.file.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;

/** Disposable diagnostic only: defer two detached planning workers, never the server/render thread. */
public final class FlightPlanningGate {
    private static final boolean HOLD="hold".equals(System.getenv("FLIGHT_PLANNING_MODE"));
    private static final long MAX_HOLD_NS=45_000_000_000L;
    private static final AtomicLong[] CALLS={new AtomicLong(),new AtomicLong()};
    private static final AtomicLong[] WAIT_NS={new AtomicLong(),new AtomicLong()};
    private static final AtomicLong[] ACTIVE={new AtomicLong(),new AtomicLong()};
    private static final AtomicLong TIMEOUTS=new AtomicLong(),INTERRUPTS=new AtomicLong();
    private static volatile boolean closed,holding;
    private static volatile long deadline,releasedNs;
    private static volatile int flight;
    private FlightPlanningGate(){}
    public static String mode(){return HOLD?"hold":"run";}
    public static synchronized void phase(int tick){
        flight=tick;
        if(!HOLD||closed)return;
        if(tick>=1000){release();return;}
        if(tick>=160&&deadline==0){deadline=System.nanoTime()+MAX_HOLD_NS;holding=true;}
    }
    public static void before(int source){
        if(!HOLD||!holding)return;
        String expected=source==0?"radaraddon-campaign-roads":source==1?"radaraddon-town-search":null;
        if(expected==null||!expected.equals(Thread.currentThread().getName()))return;
        long start=System.nanoTime();CALLS[source].incrementAndGet();ACTIVE[source].incrementAndGet();
        try{
            while(holding&&!Thread.currentThread().isInterrupted()){
                long left=deadline-System.nanoTime();
                if(left<=0){expire();break;}
                LockSupport.parkNanos(Math.min(left,10_000_000L));
            }
            if(Thread.currentThread().isInterrupted())INTERRUPTS.incrementAndGet();
        }finally{WAIT_NS[source].addAndGet(System.nanoTime()-start);ACTIVE[source].decrementAndGet();}
    }
    private static synchronized void expire(){if(holding){release();TIMEOUTS.incrementAndGet();}}
    public static synchronized void release(){if(!closed)releasedNs=System.nanoTime();closed=true;holding=false;}
    public static void finish(Path output)throws java.io.IOException{
        release();
        // Reporting never waits for a worker. An active waiter may finish after this snapshot.
        Files.writeString(output.resolve("planning-gate.txt"),"mode="+mode()+"\nflight="+flight+"\nclosed="+closed+"\nholding="+holding
            +"\nactivatedNs="+(deadline==0?0:deadline-MAX_HOLD_NS)+"\nreleasedNs="+releasedNs+"\ndeadlineNs="+deadline
            +"\nroadCalls="+CALLS[0].get()+"\ntownCalls="+CALLS[1].get()+"\nroadCompletedWaitNs="+WAIT_NS[0].get()+"\ntownCompletedWaitNs="+WAIT_NS[1].get()
            +"\nroadActiveAtSnapshot="+ACTIVE[0].get()+"\ntownActiveAtSnapshot="+ACTIVE[1].get()+"\ntimeouts="+TIMEOUTS.get()+"\ninterrupts="+INTERRUPTS.get()
            +"\nNote=Non-atomic approximate counter snapshot; completed wait counters exclude active waits. Only exact detached worker names are deferred. Release at tick1000, finish, interrupt, or 45s deadline. The deadline does not guarantee the existing planning watchdog cannot fire.\n");
    }
}
