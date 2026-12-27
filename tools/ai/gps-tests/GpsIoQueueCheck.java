package com.yourname.radaraddon.gps;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.ArrayList;

/** Allocation at a worker's selection site can stall every client holding or waiting for its monitor. */
public final class GpsIoQueueCheck {
    private static volatile int matches;

    private static void exercise(ArrayList<GpsTileWrite> empty, ArrayList<GpsTileWrite> full) {
        int correct = 0;
        GpsTileWrite first = full.get(0), last = full.get(full.size() - 1);
        for (int i = 0; i < 100_000; i++) {
            synchronized (full) {
                // The head and middle entries are retrying. At 10 the tail is due, at 20 the head wins again.
                if (GpsTileStore.firstDueWrite(empty, 100) == null) correct++;
                if (GpsTileStore.firstDueWrite(full, 5) == null) correct++;
                if (GpsTileStore.firstDueWrite(full, 10) == last) correct++;
                if (GpsTileStore.firstDueWrite(full, 20) == first) correct++;
            }
        }
        matches = correct;
    }

    private static void rotateTiles(ThreadMXBean meter, long thread) throws Exception {
        Path dir=java.nio.file.Files.createTempDirectory("gps-rotate");
        int[] colors=new int[GpsTileData.PIXELS]; short[] heights=new short[colors.length];
        byte[] quality=new byte[colors.length]; long[] mask=new long[4];
        java.util.Arrays.fill(heights,GpsTileData.UNKNOWN_HEIGHT);
        long allocated=0;
        try(var store=new GpsTileStore()){
            store.beginSession(dir);
            for(int i=0;i<24;i++){
                int lod=i%8;
                Path file=dir.resolve("l"+lod+"_"+i+"_0.bin");
                int color=0xff005500+i;
                colors[i]=color;heights[i]=(short)(90+i);quality[i]=GpsTileData.OBSERVED;
                mask[0]=1L<<i;
                long before=meter.getThreadAllocatedBytes(thread);
                boolean ok=store.saveCopy(file,lod,i,0,colors,heights,quality,mask);
                long bytes=meter.getThreadAllocatedBytes(thread)-before;
                if(i>=8)allocated+=bytes;
                // The caller immediately reuses its arrays. A slot for another LOD must
                // neither expose the caller's edits nor keep a pixel from the last tile.
                colors[i]=0;heights[i]=GpsTileData.UNKNOWN_HEIGHT;quality[i]=0;mask[0]=0;
                if(!ok||!store.awaitWrites(5000))throw new AssertionError("pending tile "+i);
                var tile=GpsTileCodec.read(file,lod,i,0);
                if(tile.colors()[i]!=color||tile.heights()[i]!=90+i||tile.chunkMask()[0]!=(1L<<i)
                        ||(i>0 && (tile.colors()[i-1]!=0||tile.quality()[i-1]!=0)))
                    throw new AssertionError("aliasing or stale contents "+i);
                java.nio.file.Files.delete(file);
            }
            if(allocated>65536)throw new AssertionError("new array per key: "+allocated);
            System.out.println("PASS 24 rotating tile keys, 8 LODs, allocated bytes/submit="+allocated/16);
        }finally{java.nio.file.Files.deleteIfExists(dir);}
    }

    public static void main(String[] args) throws Exception {
        ArrayList<GpsTileWrite> empty = new ArrayList<>(), full = new ArrayList<>();
        for (int i = 0; i < GpsTileStore.MAX_WRITES; i++) {
            GpsTileWrite job = new GpsTileWrite(Path.of("tile" + i), null);
            job.retryAt = i == GpsTileStore.MAX_WRITES - 1 ? 10 : 20;
            full.add(job);
        }
        ThreadMXBean meter = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        meter.setThreadAllocatedMemoryEnabled(true);
        long id = Thread.currentThread().getId();
        for (int i = 0; i < 4; i++) {
            meter.getThreadAllocatedBytes(id);
            exercise(empty, full);
        }
        long before = meter.getThreadAllocatedBytes(id);
        exercise(empty, full);
        long bytes = meter.getThreadAllocatedBytes(id) - before;
        if (bytes != 0 || matches != 400_000) throw new AssertionError("bytes=" + bytes + " matches=" + matches);
        rotateTiles(meter,id);
        System.out.println("PASS 400000 empty, ready, skipped-retry and FIFO selections; 0 bytes allocated");
    }
}
