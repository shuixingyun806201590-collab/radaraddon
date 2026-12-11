package flightperf.trace;

import java.util.Arrays;

/** Test-only accounting. Inputs are explicit so clock/exception cases can be tested deterministically. */
public final class FlightTraceState {
    public static final int LIMIT=128, WIDTH=12, DEPTH=128;
    public final long[] totals=new long[LIMIT*WIDTH];
    private final int[] ids=new int[DEPTH];
    private final long[] walls=new long[DEPTH],cpus=new long[DEPTH],bytes=new long[DEPTH];
    private final long[] childWall=new long[DEPTH],childCpu=new long[DEPTH],childBytes=new long[DEPTH];
    public int depth,suppressed;
    public long start,sequence,probeNs,publishNs,errors,dropped;
    public int firstFlight;
    public boolean partial;

    public void enter(int id,long now,long cpu,long allocated,boolean root,int flight) {
        if(root && (depth!=0 || suppressed!=0)) { abandon(now,cpu,allocated); partial=true; }
        if(start==0) { start=now;firstFlight=flight; }
        if(depth==DEPTH || suppressed>0) { suppressed++;partial=true;return; }
        int i=depth++;ids[i]=id;walls[i]=now;cpus[i]=cpu;bytes[i]=allocated;
        childWall[i]=childCpu[i]=childBytes[i]=0;
    }
    public boolean exit(int id,long now,long cpu,long allocated) {
        if(suppressed>0) { suppressed--;partial=true;return false; }
        int at=depth-1;while(at>=0 && ids[at]!=id)at--;
        if(at<0) { errors++;partial=true;return false; }
        while(depth-1>at) { close(now,cpu,allocated,true);partial=true; }
        close(now,cpu,allocated,false);return depth==0;
    }
    public void abandon(long now,long cpu,long allocated) {
        if(depth>0 || suppressed>0)partial=true;
        suppressed=0;while(depth>0)close(now,cpu,allocated,true);
    }
    private static long delta(long end,long begin) { return end<0 || begin<0 ? -1 : end-begin; }
    private static long sum(long a,long b) { return a<0 || b<0 ? -1 : a+b; }
    private long exclusive(long total,long child) {
        if(total<0 || child<0)return -1;
        if(child>total) { partial=true;return -1; }
        return total-child;
    }
    private void close(long now,long cpu,long allocated,boolean aborted) {
        int i=--depth,off=ids[i]*WIDTH;
        long wall=now-walls[i],c=delta(cpu,cpus[i]),b=delta(allocated,bytes[i]);
        if(wall<0) { errors++;partial=true;wall=0; }
        if(aborted) {
            totals[off+8]++;totals[off+9]+=wall;
            totals[off+10]=sum(totals[off+10],c);totals[off+11]=sum(totals[off+11],b);
        }
        else {
            totals[off]++;totals[off+1]+=wall;
            totals[off+2]=sum(totals[off+2],exclusive(wall,childWall[i]));
            totals[off+3]=sum(totals[off+3],c);
            totals[off+4]=sum(totals[off+4],exclusive(c,childCpu[i]));
            totals[off+5]=sum(totals[off+5],b);
            totals[off+6]=sum(totals[off+6],exclusive(b,childBytes[i]));
            totals[off+7]=Math.max(totals[off+7],wall);
        }
        if(depth>0) {
            childWall[depth-1]+=wall;
            childCpu[depth-1]=sum(childCpu[depth-1],c);
            childBytes[depth-1]=sum(childBytes[depth-1],b);
        }
    }
    public long[] copyAndReset() {
        long[] copy=totals.clone();discardAndReset();
        return copy;
    }
    public void discardAndReset() { Arrays.fill(totals,0);start=0;probeNs=0;partial=false;sequence++; }
}
