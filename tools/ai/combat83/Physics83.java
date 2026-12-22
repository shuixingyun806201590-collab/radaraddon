package com.yourname.radaraddon.testflight.craft;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public class Physics83 {
 public static void main(String[] args) throws Exception {
   var pool = new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new LinkedBlockingQueue<>());
   var pending = new AtomicBoolean();
   var first = new CountDownLatch(1);
   var blocker = new CountDownLatch(1);
   try {
     pool.submit(()->{first.countDown();blocker.await();return null;});
     first.await();
     var n=new AtomicInteger();
     Callable<Void> work=()->{n.incrementAndGet();return null;};
     long t=System.nanoTime();
     FlightLuaTask.submit(pool,work,pending).get(3000,TimeUnit.MILLISECONDS);
     long wait=System.nanoTime()-t;
     assert wait<1_000_000_000 && pending.get() && n.get()==0;
     for(int i=0;i<1000;i++) assert FlightLuaTask.submit(pool,work,pending).isDone();
     assert pool.getQueue().size()==1;
     blocker.countDown();pool.submit(()->{}).get();assert !pending.get() && n.get()==0;
     FlightLuaTask.submit(pool,work,pending).get(3000,TimeUnit.MILLISECONDS);
     assert n.get()==1;
     var entered=new CountDownLatch(1);
     var running=FlightLuaTask.submit(pool,()->{entered.countDown();Thread.sleep(100);return work.call();},pending);
     assert entered.await(1,TimeUnit.SECONDS);
     assert FlightLuaTask.activeWorker()>0;
     running.get(3000,TimeUnit.MILLISECONDS);assert n.get()==2;
     try {
       FlightLuaTask.submit(pool,()->{throw new IllegalStateException();},pending).get(3000,TimeUnit.MILLISECONDS);
       throw new AssertionError();
     } catch(ExecutionException expected){assert expected.getCause() instanceof IllegalStateException;}
     var d=new CraftActivityDeadline(0);
     assert !d.expired(900_000_000L,0,2_000_000_000L);
     assert !d.expired(5_710_000_000L,0,2_000_000_000L);
     assert !d.expired(6_100_000_000L,0,2_000_000_000L);
     assert d.expired(6_210_000_000L,0,2_000_000_000L);
     assert d.expired(9_210_000_000L,0,2_000_000_000L);
     pool.shutdown();
     try {FlightLuaTask.submit(pool,work,pending);throw new AssertionError();}
     catch(RejectedExecutionException expected){assert !pending.get();}
     System.out.println("PASS physics overdue queue, no replay, one entry, execution, recovery and errors "+wait+" ns "+FlightLuaTask.status());
   } finally {blocker.countDown();pool.shutdownNow();}
 }
}
