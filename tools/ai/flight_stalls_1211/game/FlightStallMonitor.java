package flightperf;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.locks.LockSupport;

/** Test-only slow-frame snapshots. Enabled explicitly; never packaged in radaraddon. */
final class FlightStallMonitor {
    static final ThreadMXBean CPU=ManagementFactory.getThreadMXBean();
    static final boolean ENABLED="1".equals(System.getenv("FLIGHT_STACKS"));
    static volatile Thread render;
    static volatile long lastEnd,sequence;
    static boolean started;
    static long cpu() { return CPU.getCurrentThreadCpuTime(); }
    static void frame(long now) {
        lastEnd=now;sequence++;
        if(!ENABLED||started||FlightPerfProbe.flight<160)return;
        if(CPU.isThreadContentionMonitoringSupported())CPU.setThreadContentionMonitoringEnabled(true);
        started=true;render=Thread.currentThread();
        Thread monitor=new Thread(FlightStallMonitor::run,"flight-slow-frame-observer");monitor.setDaemon(true);monitor.start();
    }
    private static void run() {
        Path path=FlightPerfProbe.OUT.resolve("slow-stacks.txt");
        try(var writer=Files.newBufferedWriter(path)) {
            long previousSequence=-1,previousTime=0;
            while(!FlightPerfProbe.done) {
                LockSupport.parkNanos(5_000_000L);
                long now=System.nanoTime(),current=sequence,elapsed=now-lastEnd;
                if(elapsed<70_000_000L||(current==previousSequence&&now-previousTime<50_000_000L))continue;
                previousSequence=current;previousTime=now;
                var info=CPU.getThreadInfo(render.getId(),32);if(info==null)continue;
                StackTraceElement[] stack=info.getStackTrace();
                writer.write("FRAME "+current+" flight="+FlightPerfProbe.flight+" ns="+now+" sinceEndMs="+elapsed/1e6+" cpu="+CPU.getThreadCpuTime(render.getId())+" state="+info.getThreadState()+" waitedMs="+info.getWaitedTime()+" blockedMs="+info.getBlockedTime()+" waits="+info.getWaitedCount()+" blocks="+info.getBlockedCount()+"\n");
                for(int i=0;i<Math.min(32,stack.length);i++)writer.write("  "+stack[i]+"\n");
                writer.flush();
            }
        }catch(Exception failure) { FlightPerfProbe.log("MONITOR_ERROR "+failure); }
    }
}
