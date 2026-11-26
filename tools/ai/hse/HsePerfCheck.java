package com.yourname.radaraddon.world;
import java.util.*;
public final class HsePerfCheck {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static long[] ref(ArrayDeque<long[]> rows){
  long[] out=new long[9];out[0]=rows.size();if(rows.isEmpty())return out;
  long[] time=new long[rows.size()];int i=0;
  for(long[] a:rows){time[i++]=a[0];if(a[0]>50_000_000L)out[4]++;for(int k=0;k<4;k++)out[5+k]+=a[k+1];}
  Arrays.sort(time);out[1]=time[(time.length*95+99)/100-1];out[2]=time[(time.length*99+99)/100-1];out[3]=time[time.length-1];return out;
 }
 public static void main(String[] args){
  long samples=0, comparisons=0, events=0, resets=0;
  for(int cap:new int[]{1,8,64,1200,4096})for(int seed=0;seed<8;seed++){
   Random r=new Random(seed); HsePerfWindow w=new HsePerfWindow(cap);ArrayDeque<long[]> rows=new ArrayDeque<>();check(Arrays.equals(w.snapshot(),ref(rows)));
   for(int i=0;i<15000;i++){
    long[] a=new long[5];a[0]=i%100==0?-1:r.nextInt(160_000_000);for(int k=0;k<4;k++){int n=r.nextInt(5);for(int j=0;j<n;j++)w.event(k);a[k+1]=n;events+=n;}
    if(i%101==0){w.discardPending();Arrays.fill(a,1,5,0L);}
    w.sample(a[0]);a[0]=Math.max(0,a[0]);rows.add(a);if(rows.size()>cap)rows.remove();samples++;
    if(i%47==0||i==14999){check(Arrays.equals(w.snapshot(),ref(rows)));comparisons++;}
    if(i%6001==6000){w.clear();rows.clear();check(Arrays.equals(w.snapshot(),ref(rows)));resets++;}
   }
  }
  System.out.printf("PASS samples=%d event_marks=%d comparisons=%d resets=%d%n",samples,events,comparisons,resets);
 }
}
