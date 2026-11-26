package com.yourname.radaraddon.dhground.client;
import java.util.concurrent.*;
public final class FarMeshQueueTest {
    public static void main(String[] args) throws Exception {
        DhGroundCountedQueue<Integer> q=new DhGroundCountedQueue<>();
        final int producers=4, count=20000, total=producers*count;
        ExecutorService ex=Executors.newFixedThreadPool(producers);
        java.util.ArrayList<Future<?>> futures=new java.util.ArrayList<>();
        try {
            for(int p=0;p<producers;p++) {
                final int id=p;
                futures.add(ex.submit(()->{for(int i=0;i<count;i++) q.add(id*count+i);}));
            }
            java.util.BitSet seen=new java.util.BitSet(total);
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
            int got=0;
            while(got<total) {
                if(System.nanoTime()>deadline) throw new AssertionError("timed out");
                Integer x=q.poll();
                if(x==null){Thread.yield();continue;}
                if(x<0||x>=total||seen.get(x)) throw new AssertionError("bad or duplicate item");
                seen.set(x); got++;
            }
            for(Future<?> f:futures) f.get(20,TimeUnit.SECONDS);
            if(!q.isEmpty()||q.size()!=0) throw new AssertionError("count not settled");
            for(int i=0;i<1000;i++)q.add(i);
            if(q.size()!=1000)throw new AssertionError("size");
            q.clear();
            if(q.size()!=0||!q.isEmpty())throw new AssertionError("clear");
            try {q.add(null);throw new AssertionError("accepted null");}catch(NullPointerException expected){}
            if(q.size()!=0)throw new AssertionError("null count");
            System.out.println("PASS "+total+" unique MPSC entries, drain and clear");
        } finally {ex.shutdownNow();}
    }
}
