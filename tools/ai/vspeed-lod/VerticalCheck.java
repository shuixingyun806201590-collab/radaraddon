package com.yourname.radaraddon.vs2;
import java.util.concurrent.*;
public final class VerticalCheck {
 static void check(boolean x){if(!x) throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  int races=0, covers=0;
  ExecutorService pool=Executors.newFixedThreadPool(2);
  try {
   for(int i=0;i<10000;i++){
    VsAheadRequest r=new VsAheadRequest(15);
    check(r.lower(11)); check(!r.lower(12));
    CountDownLatch gate=new CountDownLatch(1);
    Future<Boolean> a=pool.submit(()->{gate.await();return r.lower(-4);});
    Future<Integer> b=pool.submit(()->{gate.await();return r.claim();});
    gate.countDown(); boolean accepted=a.get(); int claimed=b.get();
    check(claimed==(accepted?-4:11));check(!r.lower(-8));
    try {r.claim();throw new AssertionError();}catch(IllegalStateException expected){}
    races++;
   }
  } finally {pool.shutdownNow();}
  for(int low=-4;low<=20;low++)for(int first=low;first<=24;first++)for(int n=0;n<=first-low;n++)for(int have=low;have<=24;have++){
   boolean expected=true;
   for(int sy=low;sy<Math.min(have,24);sy++) if(sy<first && sy-low>=n) expected=false;
   check(VsAheadRequest.covers(low,first,n,have,23)==expected);covers++;
  }
  System.out.println("PASS races="+races+" coverage="+covers);
 }
}
