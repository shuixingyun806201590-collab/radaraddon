package com.yourname.radaraddon.vs2;

/** Bounded server-thread wall-clock distribution, no per-sample allocation. */
public final class VsAheadTiming {
    private static final int[] LIMIT_MS={1,2,4,8,16,32,64,128,256,512,1024,2048,4096,8192};
    private final long[] bins=new long[LIMIT_MS.length+1];
    private long count,total,max;
    public void add(long ns){
        ns=Math.max(0,ns);
        int i=0;
        while(i<LIMIT_MS.length && ns>LIMIT_MS[i]*1_000_000L) i++;
        bins[i]++;count++;total+=ns;max=Math.max(max,ns);
    }
    public long count(){return count;}
    public long max(){return max;}
    public long p95UpperNs(){
        if(count==0)return 0;
        long rank=count-count/20, sum=0;
        for(int i=0;i<bins.length;i++){
            sum+=bins[i];
            if(sum>=rank)return i==LIMIT_MS.length?max:Math.min(max,LIMIT_MS[i]*1_000_000L);
        }
        return max;
    }
    public String status(){
        return String.format(java.util.Locale.ROOT,"%d samples avg %.2f/p95<=%.2f/max %.2f ms",count,count==0?0:total/1e6/count,p95UpperNs()/1e6,max/1e6);
    }
    /** Highest non-air voxel layer, identical to a full ascending scan. */
    public static int highest(byte[] dense){
        if(dense.length==1)return dense[0]==0?-1:15;
        for(int i=dense.length-1;i>=0;i--)if(dense[i]!=0)return i>>8;
        return -1;
    }
}
