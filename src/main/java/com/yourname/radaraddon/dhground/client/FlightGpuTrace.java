package com.yourname.radaraddon.dhground.client;

import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL33C;
import java.util.Arrays;

/** Render thread only. Timestamp spans include queue starvation and presentation, not GPU utilization.
 * Read only available queries. Missing/late samples stay -1, never attributed to a later frame. */
final class FlightGpuTrace {
    private static final int SLOTS=12, MARKS=4;
    private static final int[] ids=new int[SLOTS*MARKS], mask=new int[SLOTS], row=new int[SLOTS];
    // Queries complete several frames later, possibly across a trace page boundary.
    private static final long[][] target = new long[SLOTS][];
    private static int slot;
    private static boolean enabled;
    private FlightGpuTrace(){}
    static void start(){
        if(!com.yourname.radaraddon.client.perf.GpuProbe.supported())return;
        GL15C.glGenQueries(ids);
        Arrays.fill(mask,0);
        Arrays.fill(row,-1);
        slot=0;
        enabled=true;
    }
    static void mark(int index){
        if(!enabled || (mask[slot]&(1<<index))!=0 || (index!=0 && mask[slot]==0))return;
        GL33C.glQueryCounter(ids[slot*MARKS+index],GL33C.GL_TIMESTAMP);
        mask[slot]|=1<<index;
    }
    static void boundary(long[] rows,int offset){
        if(!enabled)return;
        if(offset>=0 && mask[slot]!=0){
            mark(3);
            row[slot]=offset;
            target[slot]=rows;
        }
        slot=(slot+1)%SLOTS;
        collect(slot);
        mask[slot]=0;
        row[slot]=-1;
        mark(0);
    }
    private static void collect(int s){
        long[] rows=target[s];
        target[s]=null;
        if(row[s]<0)return;
        int base=s*MARKS;
        for(int i=0;i<MARKS;i++)if((mask[s]&(1<<i))!=0 &&
            GL15C.glGetQueryObjecti(ids[base+i],GL15C.GL_QUERY_RESULT_AVAILABLE)==0)return;
        long start=timestamp(base),end=timestamp(base+3);
        long level=(mask[s]&2)!=0?timestamp(base+1):-1;
        long gui=(mask[s]&4)!=0?timestamp(base+2):-1;
        if(end<start)return;
        int o=row[s];
        rows[o]=end-start;
        if(level>=start && level<=end){
            rows[o+1]=level-start;
            if(gui>=level && gui<=end)rows[o+2]=gui-level;
        }
    }
    private static long timestamp(int id){
        return GL33C.glGetQueryObjecti64(ids[id],GL15C.GL_QUERY_RESULT);
    }
    static void stop(){
        if(!enabled)return;
        enabled=false;
        try { for(int i=0;i<SLOTS;i++)collect(i); }
        finally {
            Arrays.fill(target, null);
            GL15C.glDeleteQueries(ids);
        }
    }
}
