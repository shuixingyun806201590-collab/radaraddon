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
    private static byte[] groups = new byte[0];

    static byte group(String name) {
        if (name.startsWith("C2ME worker")) return 1;
        if (name.startsWith("DH-World Gen")) return 2;
        if (name.startsWith("DH-")) return 3;
        if (name.endsWith(" - Light")) return 4;
        if (name.startsWith("Worker-Main-")) return 5;
        if (name.equals("radaraddon-campaign-city")) return 16;
        if (name.equals("radaraddon-campaign-roads")) return 17;
        if (name.equals("radaraddon-campaign-files")) return 18;
        if (name.startsWith("radaraddon-campaign")) return 6;
        if (name.equals("Render thread")) return 7;
        if (name.equals("Server thread")) return 8;
        if (name.equals("radaraddon-base-height-0") || name.equals("radaraddon-base-height-1")) return 9;
        if (name.startsWith("Chunk Render") || name.startsWith("Chunk Builder") || name.startsWith("ChunkBuilder")) return 10;
        if (name.startsWith("Physics thread") || name.startsWith("Valkyrien")) return 11;
        if (name.startsWith("radaraddon-gps") || name.startsWith("Xaero") || name.startsWith("World Map")) return 12;
        if (name.startsWith("Netty")) return 13;
        if (name.startsWith("radaraddon-")) return 14;
        if (name.startsWith("ForkJoinPool")) return 15;
        return 0;
    }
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
            long[] amounts = new long[19];
            long otherMax=0, otherId=-1;
            byte[] nextGroups = new byte[current.length];
            for(int i=0;i<current.length;i++){
                int old=Arrays.binarySearch(ids,current[i]);
                if (old >= 0) nextGroups[i] = groups[old];
                if(old<0 || bytes[old]<0 || next[i]<bytes[old])continue;
                long delta=next[i]-bytes[old];
                total+=delta;
                // Resolve only significant, previously unclassified contributors, without stacks.
                if (delta >= (1L << 20) && nextGroups[i] == 0) {
                    var thread = bean.getThreadInfo(current[i], 0);
                    if (thread != null) nextGroups[i] = (byte) (group(thread.getThreadName()) + 1);
                }
                amounts[Math.max(0, nextGroups[i] - 1)] += delta;
                if (nextGroups[i]==1 && delta>otherMax) { otherMax=delta; otherId=current[i]; }
                if(delta>max){max=delta;top=current[i];}
            }
            if(previous!=0 && top>0) {
                var info=bean.getThreadInfo(top,0);
                var runtime=Runtime.getRuntime();
                var unknown=otherId<0 ? null : otherId==top ? info : bean.getThreadInfo(otherId,0);
                RadarAddonMod.LOGGER.info("[AllocationWindow] ms={} heapMiB={} maxMiB={} gcDelta={} survivingThreadsMiB={} top={} topMiB={} c2meMiB={} dhGenMiB={} dhOtherMiB={} lightMiB={} workerMiB={} campaignMiB={} renderMiB={} serverMiB={} otherMiB={} dhDeferrals={} heightMiB={} meshMiB={} vsMiB={} gpsMiB={} netMiB={} addonMiB={} commonPoolMiB={} unknownTop={} unknownMiB={} cityMiB={} roadsMiB={} filesMiB={} streamPacing={}",
                        (now-previous)/1000000,(runtime.totalMemory()-runtime.freeMemory())>>20,runtime.maxMemory()>>20,
                        gc-collections,total>>20,info==null?"exited":info.getThreadName(),max>>20,
                        amounts[1]>>20,amounts[2]>>20,amounts[3]>>20,amounts[4]>>20,amounts[5]>>20,
                        (amounts[6]+amounts[16]+amounts[17]+amounts[18])>>20,amounts[7]>>20,amounts[8]>>20,amounts[0]>>20,GenerationPressure.drainDeferrals(),amounts[9]>>20,
                        amounts[10]>>20,amounts[11]>>20,amounts[12]>>20,amounts[13]>>20,amounts[14]>>20,amounts[15]>>20,
                        unknown==null?"-":unknown.getThreadName(),otherMax>>20,amounts[16]>>20,amounts[17]>>20,amounts[18]>>20,
                        com.yourname.radaraddon.world.TerrainPacing.streaming(now));
            }
            groups=nextGroups;ids=current;bytes=next;previous=now;collections=gc;
        } catch(RuntimeException | LinkageError unsupported){unavailable=true;}
        finally {running.set(false);}
    }
}
