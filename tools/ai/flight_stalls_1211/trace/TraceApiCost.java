import java.lang.management.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.locks.LockSupport;

/** Actual installed JDK API cost, without Minecraft. Measurements exclude printing and pacing. */
public final class TraceApiCost {
 static final ThreadMXBean CPU=ManagementFactory.getThreadMXBean();
 static final com.sun.management.ThreadMXBean ALLOC=(com.sun.management.ThreadMXBean)CPU;
 static final com.sun.management.OperatingSystemMXBean OS=(com.sun.management.OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
 static volatile long sink;static volatile Object objectSink;
 interface Action{void run();}
 record Case(String name,Action action){}
 static final Case[] CASES={
  new Case("empty",()->sink++),
  new Case("getProcessCpuTime",()->sink=OS.getProcessCpuTime()),
  new Case("getProcessCpuLoad",()->sink=Double.doubleToLongBits(OS.getProcessCpuLoad())),
  new Case("getCpuLoad",()->sink=Double.doubleToLongBits(OS.getCpuLoad())),
  new Case("getFreeMemorySize",()->sink=OS.getFreeMemorySize()),
  new Case("getThreadInfo_idsIncluded",()->objectSink=CPU.getThreadInfo(CPU.getAllThreadIds(),0)),
  new Case("v2_system_combined",()->{sink=OS.getProcessCpuTime();sink=Double.doubleToLongBits(OS.getProcessCpuLoad());sink=Double.doubleToLongBits(OS.getCpuLoad());sink=Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory();sink=Runtime.getRuntime().totalMemory();sink=OS.getFreeMemorySize();})
 };
 static void measure(String mode,Case c,int count,long pacing){
  long[] wall=new long[count],cpu=new long[count],bytes=new long[count];long id=Thread.currentThread().threadId();
  for(int i=0;i<count;i++){
   long deadline=System.nanoTime()+pacing,alloc=ALLOC.getThreadAllocatedBytes(id),beforeCpu=CPU.getCurrentThreadCpuTime(),before=System.nanoTime();
   c.action().run();
   wall[i]=System.nanoTime()-before;cpu[i]=CPU.getCurrentThreadCpuTime()-beforeCpu;bytes[i]=ALLOC.getThreadAllocatedBytes(id)-alloc;
   while(pacing>0){long left=deadline-System.nanoTime();if(left<=0)break;LockSupport.parkNanos(left);}
  }
  long[] sorted=wall.clone();Arrays.sort(sorted);
  System.out.printf(Locale.ROOT,"%s,%s,%d,%d,%.6f,%.6f,%.6f,%.6f,%d,%d%n",mode,c.name(),count,CPU.getThreadCount(),Arrays.stream(wall).sum()/1e6/count,sorted[count/2]/1e6,sorted[count-1]/1e6,Arrays.stream(cpu).sum()/1e6/count,Arrays.stream(bytes).sum()/count,Arrays.stream(cpu).sum());
 }
 public static void main(String[] args)throws Exception{
  CPU.setThreadCpuTimeEnabled(true);ALLOC.setThreadAllocatedMemoryEnabled(true);
  System.out.println("JAVA="+System.getProperty("java.runtime.version")+" VM="+System.getProperty("java.vm.vendor")+" processors="+OS.getAvailableProcessors());
  System.out.println("mode,api,calls,threads,wallMeanMs,wallMedianMs,wallMaxMs,threadCpuMeanMs,allocatedBytesMean,totalThreadCpuNs");
  // First-call setup is separately visible; tight calls can hit native refresh caching.
  if(args.length==0){
   for(Case c:CASES)measure("first",c,1,0);
   for(int round=0;round<2;round++)for(Case c:CASES)measure("tight"+round,c,24,0);
   for(Case c:CASES)if(!c.name().equals("empty"))measure("paced250ms",c,12,250_000_000L);
  }else measure("first",CASES[2],1,0);
  // Query cost can depend on Java thread count; parked threads add no workload in the measured loop.
  var threads=new ArrayList<Thread>();var release=new CountDownLatch(1);var ready=new CountDownLatch(256);
  try{for(int i=0;i<256;i++){Thread t=new Thread(()->{ready.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}},"trace-api-parked");t.setDaemon(true);t.start();threads.add(t);}ready.await();
   measure("parked256",CASES[5],48,0);
   if(args.length>0){measure("parked256_paced250ms",CASES[2],12,250_000_000L);measure("parked256_paced250ms",CASES[6],12,250_000_000L);}
  }finally{release.countDown();for(Thread t:threads)t.join();}
 }
}
