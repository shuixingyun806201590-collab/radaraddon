package com.yourname.radaraddon.dhground;

import java.lang.management.ManagementFactory;
import java.util.Arrays;

public final class Revision86Check {
    static volatile DhGroundObjectChunk sink;
    public static void main(String[] args) {
        int n=8192;
        int[] offsets=new int[257], color=new int[n];
        short[] lo=new short[n], hi=new short[n], ids=new short[n];
        byte[] kinds=new byte[n], lights=new byte[n*6], modes={0};
        String[] names={"test"};
        for(int i=0;i<=256;i++) offsets[i]=i*32;
        for(int i=0;i<n;i++) { lo[i]=(short)(i%32); hi[i]=(short)(lo[i]+1); }
        Arrays.fill(kinds,(byte)1);
        var chunk=new DhGroundObjectChunk(0,0,0,32,0,offsets,lo,hi,color,kinds,names,modes,ids,lights);
        var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long before=bean.getCurrentThreadAllocatedBytes();
        for(int i=1;i<=256;i++) sink=new DhGroundObjectChunk(0,0,0,32,i,offsets,lo,hi,color,kinds,names,modes,ids,lights);
        long mid=bean.getCurrentThreadAllocatedBytes();
        for(int i=1;i<=256;i++) sink=chunk.withRevision(i);
        long end=bean.getCurrentThreadAllocatedBytes();
        color[0]=1; lights[0]=1; names[0]="other"; offsets[0]=1;
        if(sink.revision!=256 || chunk.revision!=0 || !sink.sameContent(chunk) || sink.color(0)!=0
                || sink.light(0,0)!=0 || !sink.material(0).equals("test") || sink.offset(0)!=0
                || sink.withRevision(256)!=sink || end-mid >= (mid-before)/10) throw new AssertionError();
        try { sink.withRevision(-1); throw new AssertionError(); } catch(IllegalArgumentException expected) {}
        System.out.printf("PASS revision ownership, bytes per 8192-span revision %d -> %d%n",
                (mid-before)/256,(end-mid)/256);
    }
}
