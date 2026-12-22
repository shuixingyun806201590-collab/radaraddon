package com.yourname.radaraddon.dhground.client;
public class Trace83 {
 public static void main(String[] args) throws Exception {
  for(int i=0;i<=12_000;i++){
    long t=i*1_000_000L;
    assert DhGroundStallSampler.lateDue(t,0,t)==(i>=500 && i<10000);
    assert !DhGroundStallSampler.lateDue(t,3,Long.MAX_VALUE);
  }
  long now=System.nanoTime();
  var s=new DhGroundStallSampler(Thread.currentThread(),now);
  var a=s.getClass().getDeclaredField("attempts");a.setAccessible(true);a.setInt(s,512);
  s.boundary(now-5_000_000_000L);s.start();
  Thread.sleep(300);s.stop();assert s.report().contains("sample t=");
  System.out.println("PASS trace long-stall reserve after 512 attempts, 5s gap");
 }
}