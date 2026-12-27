package com.yourname.radaraddon.gps;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Real writer, deterministic pending-read ordering, isolated caller-thread allocation. */
public final class TileWriteChecks {
    static void check(boolean ok) { if(!ok)throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory("gps109-");
        Path file=dir.resolve("l0_0_0.bin");
        int[] color=new int[GpsTileData.PIXELS];
        short[] height=new short[color.length];
        byte[] quality=new byte[color.length];
        long[] mask=new long[4];
        Arrays.fill(height,GpsTileData.UNKNOWN_HEIGHT);
        Arrays.fill(color,GpsTileData.BLANK);
        var memory=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long id=Thread.currentThread().getId();
        try(var store=new GpsTileStore()){
            long epoch=store.beginSession(dir);
            synchronized(store){
                color[3]=0xff11dd33;height[3]=33;quality[3]=GpsTileData.OBSERVED;mask[0]=4;
                check(store.saveCopy(file,0,0,0,color,height,quality,mask));
                color[3]=0xff112234;height[3]=55;quality[3]=GpsTileData.SEED;mask[0]=8;
                check(store.saveCopy(file,0,0,0,color,height,quality,mask));
                check(store.pendingWrites()==1);
                check(store.request(dir,0,0,0,epoch));
                color[3]=0xff999999;
            }
            check(store.awaitWrites(8000));
            var before=store.poll().data();
            check(before.colors()[3]==0xff11dd33 && before.heights()[3]==33 && before.chunkMask()[0]==12);
            quality[3]=GpsTileData.OBSERVED;
            long[] bytes=new long[2];
            for(int i=0;i<48;i++){
                color[3]=0xffcc0000+i;
                long start=memory.getThreadAllocatedBytes(id);
                if((i&1)==0)check(store.save(file,new GpsTileData(0,0,0,color,height,quality,mask)));
                else check(store.saveCopy(file,0,0,0,color,height,quality,mask));
                if(i>=16)bytes[i&1]+=memory.getThreadAllocatedBytes(id)-start;
                color[3]=0xffffffff;
                check(store.awaitWrites(8000));
            }
            check(before.colors()[3]==0xff11dd33 && before.heights()[3]==33);
            var after=GpsTileCodec.read(file,0,0,0);
            check(after.colors()[3]==0xffcc002f && after.heights()[3]==55 && after.chunkMask()[0]==12);
            System.out.println("PASS coalesce/alias/CRC. Warm caller bytes per write "+bytes[0]/16+" -> "+bytes[1]/16);
            check(bytes[0]>0 && bytes[1]<bytes[0]/10);
        }finally{
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
    }
}
