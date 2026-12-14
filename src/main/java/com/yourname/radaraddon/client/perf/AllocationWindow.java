package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.RadarAddonMod;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

/** Once per full FrameCost window, off the render thread. Never enables JVM instrumentation. */
final class AllocationWindow {
    private static final AtomicBoolean running=new AtomicBoolean();
    private static volatile boolean unavailable;
    private static long[] ids=new long[0], bytes=new long[0];
    private static long previous, collections;
    static void request(){
        if(unavailable || !running.compareAndSet(false,true))return;
        try { net.minecraft.Util.backgroundExecutor().execute(AllocationWindow::sample); }
        catch(java.util.concurrent.RejectedExecutionException stopped){running.set(false);}
    }
    private static void sample(){
        try {
            if(!(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean)
                    || !bean.isThreadAllocatedMemorySupported() || !bean.isThreadAllocatedMemoryEnabled()){
                unavailable=true;return;
            }
            long now=System.nanoTime(), gc=0;
            for(var collector:ManagementFactory.getGarbageCollectorMXBeans())
                gc+=Math.max(0,collector.getCollectionCount());
            long[] current=bean.getAllThreadIds();
            Arrays.sort(current);
            long[] next=bean.getThreadAllocatedBytes(current);
            long max=0,total=0,top=-1;
            for(int i=0;i<current.length;i++){
                int old=Arrays.binarySearch(ids,current[i]);
                if(old<0 || bytes[old]<0 || next[i]<bytes[old])continue;
                long delta=next[i]-bytes[old];
                total+=delta;
                if(delta>max){max=delta;top=current[i];}
            }
            if(previous!=0 && top>0) {
                var info=bean.getThreadInfo(top,0);
                var runtime=Runtime.getRuntime();
                RadarAddonMod.LOGGER.info("[AllocationWindow] ms={} heapMiB={} maxMiB={} gcDelta={} survivingThreadsMiB={} top={} topMiB={}",
                        (now-previous)/1000000,(runtime.totalMemory()-runtime.freeMemory())>>20,runtime.maxMemory()>>20,
                        gc-collections,total>>20,info==null?"exited":info.getThreadName(),max>>20);
            }
            ids=current;bytes=next;previous=now;collections=gc;
        } catch(RuntimeException | LinkageError unsupported){unavailable=true;}
        finally {running.set(false);}
    }
}
