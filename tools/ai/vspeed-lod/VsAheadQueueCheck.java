package com.yourname.radaraddon.vs2;
import java.util.*;
import java.util.concurrent.*;
public final class VsAheadQueueCheck {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  int runs=200;
  for(int run=0;run<runs;run++){
   ThreadPoolExecutor p=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new PriorityBlockingQueue<>());
   CountDownLatch started=new CountDownLatch(1), release=new CountDownLatch(1);
   List<Integer> result=Collections.synchronizedList(new ArrayList<>());
   try{
    VsAheadJob active=new VsAheadJob(0,0,()->{started.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}});
    active.submit(p);check(started.await(2,TimeUnit.SECONDS));
    VsAheadJob a=new VsAheadJob(100,1,()->result.add(1)), b=new VsAheadJob(50,2,()->result.add(2)), c=new VsAheadJob(50,3,()->result.add(3)), d=new VsAheadJob(25,4,()->result.add(4));
    a.submit(p);b.submit(p);c.submit(p);d.submit(p);
    check(!b.promote(48));check(a.promote(20));check(!a.promote(21));check(!active.cancelQueued());check(d.cancelQueued());check(!d.cancelQueued());check(p.getQueue().size()==3);
    release.countDown();p.shutdown();check(p.awaitTermination(2,TimeUnit.SECONDS));check(result.equals(List.of(1,2,3)));check(!a.promote(0));
   }finally{release.countDown();p.shutdownNow();}
  }
  System.out.println("VsAheadQueueCheck PASS: "+runs+" real executor rounds");
 }
}
