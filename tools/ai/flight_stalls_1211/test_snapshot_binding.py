#!/usr/bin/env python3
"""Real terrain classes: lifecycle, ThreadLocal release and measured before/after allocation."""
from pathlib import Path
import json
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / 'tools/ai/airborne_reliability_regression'))
from track_probe import compile_probe, run

HARNESS = r'''
import com.yourname.radaraddon.worldgen.zone.*;
import java.lang.ref.WeakReference;
import java.lang.management.ManagementFactory;
import java.util.concurrent.*;
public class SnapshotBindingProbe {
 static int checks;
 static volatile Object sink;
 static void check(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
 static TerrainWorldSnapshot make(Object owner,long seed){TerrainWorldSnapshot.begin(owner,seed);TerrainWorldSnapshot.publish(owner,seed,null,null);return TerrainWorldSnapshot.capture(owner,seed);}
 static void illegal(Runnable action,String name){try{action.run();throw new AssertionError(name);}catch(IllegalStateException expected){checks++;}}
 static WeakReference<?>[] released(){
  Object owner=new Object();TerrainWorldSnapshot snapshot=make(owner,30);TerrainWorldScope scope=TerrainWorldSnapshot.bind(snapshot);
  TerrainWorldSnapshot.end(owner);scope.close();
  return new WeakReference<?>[]{new WeakReference<>(owner),new WeakReference<>(snapshot),new WeakReference<>(scope)};
 }
 static void loop(TerrainWorldSnapshot snapshot,int count){
  for(int i=0;i<count;i++){
   TerrainWorldSnapshot.bound();
   try(var scope=TerrainWorldSnapshot.bind(snapshot)){sink=TerrainWorldSnapshot.bound();}
   TerrainWorldSnapshot.bound();
  }
  sink=null;
 }
 public static void main(String[] args)throws Exception {
  Object ownerA=new Object(),ownerB=new Object();
  var a=make(ownerA,10);check(a.isCurrent(ownerA,10),"initial world current");
  var outer=TerrainWorldSnapshot.bind(a);check(TerrainWorldSnapshot.bound()==a,"outer bound");
  var b=make(ownerB,20);check(!a.isCurrent()&&b.isCurrent(),"world replacement invalidates old publish");
  check(TerrainWorldSnapshot.bound()==a,"bound worker retains old inputs");
  var inner=TerrainWorldSnapshot.bind(b);check(TerrainWorldSnapshot.bound()==b,"nested bound");
  illegal(outer::close,"out of order close rejected");check(TerrainWorldSnapshot.bound()==b,"failed close preserves inner");
  inner.close();check(TerrainWorldSnapshot.bound()==a,"inner close restores outer");inner.close();check(TerrainWorldSnapshot.bound()==a,"duplicate close harmless");
  RuntimeException failure=new RuntimeException("fixture");
  try(var scope=TerrainWorldSnapshot.bind(b)){throw failure;}catch(RuntimeException ex){check(ex==failure,"exception retained");}
  check(TerrainWorldSnapshot.bound()==a,"exception restores outer");
  var pool=Executors.newSingleThreadExecutor();
  try{
   check(pool.submit(()->TerrainWorldSnapshot.bound()==null).get(),"other thread unbound");
   check(pool.submit(()->{try{outer.close();return false;}catch(IllegalStateException expected){return true;}}).get(),"cross-thread close rejected");
   check(TerrainWorldSnapshot.bound()==a,"wrong-thread close preserves owner binding");
   check(pool.submit(()->{try(var scope=TerrainWorldSnapshot.bind(b)){return TerrainWorldSnapshot.bound()==b;}}).get(),"worker binds independently");
   check(pool.submit(()->TerrainWorldSnapshot.bound()==null).get(),"worker closes to null");
   TerrainWorldSnapshot.end(ownerA);check(b.isCurrent(),"old world end cannot clear new world");
   TerrainWorldSnapshot.end(ownerB);check(!b.isCurrent()&&TerrainWorldSnapshot.capture(ownerB,20)==null,"world close invalidates capture");
   check(TerrainWorldSnapshot.bound()==a,"world close does not mutate bound job inputs");
   outer.close();check(TerrainWorldSnapshot.bound()==null,"outer closes to unbound");
   // Keep the pool thread alive while checking it retains neither its completed job nor its owner.
   WeakReference<?>[] refs=pool.submit(SnapshotBindingProbe::released).get();
   for(int attempt=0;attempt<30&&java.util.Arrays.stream(refs).anyMatch(r->r.get()!=null);attempt++){System.gc();Thread.sleep(20);}
   for(var ref:refs)check(ref.get()==null,"closed worker does not retain world/snapshot/scope");
  }finally{pool.shutdownNow();}
  var snapshot=make(ownerA,40);
  var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
  check(bean.isThreadAllocatedMemorySupported(),"allocation counter available");bean.setThreadAllocatedMemoryEnabled(true);
  loop(snapshot,150000);long minimum=Long.MAX_VALUE;int count=250000;
  for(int r=0;r<3;r++){long start=bean.getThreadAllocatedBytes(Thread.currentThread().getId());loop(snapshot,count);long bytes=bean.getThreadAllocatedBytes(Thread.currentThread().getId())-start;minimum=Math.min(minimum,bytes);}
  TerrainWorldSnapshot.end(ownerA);check(TerrainWorldSnapshot.bound()==null,"allocation run cleans binding");
  System.out.println("{\"checks\":"+checks+",\"bytesPerIteration\":"+(minimum/(double)count)+"}");
 }
}
'''


def main():
    base = ROOT / 'src/main/java/com/yourname/radaraddon/worldgen'
    relative = 'src/main/java/com/yourname/radaraddon/worldgen/zone/TerrainWorldSnapshot.java'
    with tempfile.TemporaryDirectory(prefix='snapshot-binding-') as td:
        results = {}
        for variant in ('current', 'before'):
            work = Path(td) / variant
            work.mkdir()
            snapshot = base / 'zone/TerrainWorldSnapshot.java'
            if variant == 'before':
                snapshot = work / 'TerrainWorldSnapshot.java'
                snapshot.write_text(run(['git', '-C', str(ROOT), 'show', '750307567:' + relative]).stdout, encoding='utf-8')
            sources = [snapshot, base / 'zone/TerrainWorldScope.java', base / 'zone/ZoneDistanceTable.java', base / 'continent/ContinentGuide.java']
            out = compile_probe(work, sources, {'SnapshotBindingProbe': HARNESS})
            result = run(['java', '-XX:-DoEscapeAnalysis', '-cp', str(out), 'SnapshotBindingProbe'])
            results[variant] = json.loads(result.stdout.strip())
        if results['before']['bytesPerIteration'] - results['current']['bytesPerIteration'] < 24:
            raise AssertionError('ThreadLocal Entry allocation not removed: ' + str(results))
        print('PASS production snapshot lifecycle and allocation:', json.dumps(results))
        print('Measured warmed bind/bound/close loops with escape analysis disabled; retained pool thread releases world/snapshot/scope. NOT_RUN live DH allocation/performance.')


if __name__ == '__main__':
    main()
