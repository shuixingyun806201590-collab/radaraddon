"""Actual DH raw-worker concurrency, ownership, queue and cancellation checks; no DH/MC implementation doubles needed."""
from pathlib import Path
import os,shutil,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2];SRC=ROOT/'src/main/java/com/yourname/radaraddon/client/worldmap'
JAVA=r'''package com.yourname.radaraddon.client.worldmap;
import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;import java.util.function.*;
public class DhWorkerProbe{
 static int checks;static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}static void waitFor(BooleanSupplier b)throws Exception{long until=System.nanoTime()+3_000_000_000L;while(!b.getAsBoolean()){if(System.nanoTime()>until)throw new AssertionError("DH worker wait timeout");Thread.sleep(2);}}
 static WorldMapDhResult result(WorldMapDhWorker w,long epoch,Object wrap,int x)throws Exception{final WorldMapDhResult[] r={null};waitFor(()->(r[0]=w.poll(epoch,wrap,x,0))!=null);return r[0];}
 static class Source implements WorldMapDhSource{
  final Set<Long> threads=ConcurrentHashMap.newKeySet();final AtomicInteger creates=new AtomicInteger(),queries=new AtomicInteger(),clears=new AtomicInteger(),inside=new AtomicInteger();
  volatile CountDownLatch gate,entered;volatile boolean ignoreInterrupt,failClear,empty,fail,oversize;volatile Object used;
  void thread(){if(!Thread.currentThread().getName().equals("radaraddon-gps-dh"))throw new AssertionError("DH called on client thread");threads.add(Thread.currentThread().getId());}
  public Object createCache(){thread();creates.incrementAndGet();return new Object();}
  public Object[] query(Object wrapper,int x,int z,Object cache)throws Exception{thread();inside.incrementAndGet();queries.incrementAndGet();used=cache;try{CountDownLatch g=gate;if(g!=null){entered.countDown();for(;;){try{g.await();break;}catch(InterruptedException stop){if(!ignoreInterrupt)throw stop;}}}if(fail)throw new IllegalArgumentException();return empty?new Object[0]:oversize?new Object[4097]:new Object[]{cache,x};}finally{inside.decrementAndGet();}}
  public void clearCache(Object cache){thread();if(inside.get()!=0)throw new AssertionError("pool cleared during live query");clears.incrementAndGet();if(failClear)throw new IllegalStateException();}
 }
 public static void main(String[] args)throws Exception{
  WorldMapDhWorker w=new WorldMapDhWorker();Source s=new Source();Object old=new Object(),fresh=new Object();s.gate=new CountDownLatch(1);s.entered=new CountDownLatch(1);s.ignoreInterrupt=true;
  ok(w.submit(1,old,0,0,s),"first query accepted");ok(s.entered.await(3,TimeUnit.SECONDS),"worker enters raw query");Object oldCache=s.used;
  long start=System.nanoTime();ok(w.poll(1,old,0,0)==null,"slow query remains pending");ok(System.nanoTime()-start<100_000_000L,"poll never waits for DH IO");
  ok(w.submit(1,old,0,0,s)&&s.queries.get()==1,"duplicate pending coalesced");for(int i=1;i<8;i++)ok(w.submit(1,old,i,0,s),"bounded job accepted");ok(!w.submit(1,old,8,0,s)&&w.occupied()==8,"hard8 budget includes running");
  start=System.nanoTime();w.invalidate(2);ok(System.nanoTime()-start<100_000_000L&&s.clears.get()==0,"logout cancels without waiting or clearing active pooled source");
  for(int i=0;i<7;i++)ok(w.submit(2,fresh,i,0,s),"new session queues behind old noninterruptible IO");ok(!w.submit(2,fresh,7,0,s)&&w.occupied()==8,"cancelled still-running orphan consumes one slot");
  s.gate.countDown();for(int i=0;i<7;i++)ok(result(w,2,fresh,i).error()==null,"fresh epoch query completes");ok(w.poll(1,old,0,0)==null,"old raw result cannot cross epoch");ok(s.clears.get()>=1&&s.used!=oldCache,"new epoch uses a fresh cache");ok(s.threads.size()==1,"same worker owns create query and clear across sessions");
  s.gate=null;for(int i=0;i<8;i++)w.submit(2,fresh,100+i,0,s);waitFor(()->s.queries.get()>=16);Thread.sleep(20);ok(w.submit(2,fresh,999,0,s),"panning away can evict abandoned ready results");ok(result(w,2,fresh,999).error()==null&&w.occupied()<=8,"new view progresses without unbounded ready queue");
  Object before=s.used;s.failClear=true;w.invalidate(3);w.submit(3,fresh,0,0,s);ok(result(w,3,fresh,0).error()==null&&s.used!=before,"cleanup exception cannot retain old world cache");ok(w.failure().contains("缓存释放失败"),"cleanup failure remains observable");s.failClear=false;
  Object a=new String("same"),b=new String("same");w.submit(3,a,1,0,s);waitFor(()->s.queries.get()>=18);Thread.sleep(10);ok(w.poll(3,b,1,0)==null,"equal names do not replace wrapper identity");ok(result(w,3,a,1).error()==null,"exact wrapper owns result");
  s.empty=true;w.submit(3,fresh,2,0,s);WorldMapDhResult empty=result(w,3,fresh,2);ok(empty.error()==null&&empty.points().length==0,"empty result completes instead of permanent pending");s.empty=false;
  s.fail=true;w.submit(3,fresh,3,0,s);ok(result(w,3,fresh,3).error()!=null,"query exception delivered");s.fail=false;
  s.oversize=true;w.submit(3,fresh,4,0,s);WorldMapDhResult huge=result(w,3,fresh,4);ok(huge.error()!=null&&huge.points().length==0,"oversize raw payload is not retained");s.oversize=false;
  w.close();waitFor(()->s.inside.get()==0);ok(!w.submit(4,fresh,5,0,s),"closed worker rejects work");
  WorldMapDhWorker timed=new WorldMapDhWorker(100_000_000L);Source blocked=new Source();blocked.gate=new CountDownLatch(1);blocked.entered=new CountDownLatch(1);timed.submit(1,old,0,0,blocked);blocked.entered.await(3,TimeUnit.SECONDS);Thread.sleep(150);
  WorldMapDhResult timeout=timed.poll(1,old,0,0);ok(timeout!=null&&timeout.error().contains("超时"),"deadline delivers explicit timeout");waitFor(()->blocked.inside.get()==0);blocked.gate=null;
  timed.submit(1,old,1,0,blocked);ok(result(timed,1,old,1).error()==null&&blocked.threads.size()==1,"interrupted wait recovers on the same worker");timed.close();
  System.out.println("PASS: "+checks+" production DH worker concurrency/ownership/bounds checks");
 }
}'''
def main():
 home=Path(os.environ.get('JAVA_HOME','C:/Program Files/BellSoft/LibericaJDK-17'));javac=home/'bin/javac.exe';java=home/'bin/java.exe'
 if not javac.exists():javac=shutil.which('javac');java=shutil.which('java')
 with tempfile.TemporaryDirectory(prefix='gps-dh-worker-') as tmp:
  work=Path(tmp);probe=work/'DhWorkerProbe.java';probe.write_text(JAVA,encoding='utf8');classes=work/'classes';classes.mkdir()
  files=[SRC/n for n in ['WorldMapDhSource.java','WorldMapDhKey.java','WorldMapDhJob.java','WorldMapDhResult.java','WorldMapDhWorker.java']]
  subprocess.run([str(javac),'-encoding','UTF-8','-d',str(classes),*map(str,files),str(probe)],check=True)
  subprocess.run([str(java),'-Xmx128m','-cp',str(classes),'com.yourname.radaraddon.client.worldmap.DhWorkerProbe'],check=True)
if __name__=='__main__':main()
