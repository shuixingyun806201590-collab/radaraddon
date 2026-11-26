package com.yourname.radaraddon.vs2;
import java.util.*;
public final class TimingCheck {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  Random r=new Random(271127); long scan=0,old=0;int cases=0;
  for(int kind=0;kind<4;kind++)check(VsAheadTiming.highest(new byte[]{(byte)kind})==(kind==0?-1:15));
  for(int i=0;i<10000;i++){
   byte[] a=new byte[4096]; int high=r.nextInt(17)-1;
   for(int k=0;k<(high+1)*256;k++) if(r.nextInt(8)==0)a[k]=(byte)(1+r.nextInt(3));
   int ref=-1; for(int k=0;k<a.length;k++)if(a[k]!=0)ref=k>>8;
   check(ref==VsAheadTiming.highest(a));int k=a.length-1;while(k>=0&&a[k]==0)k--;scan+=a.length-Math.max(0,k);old+=4096;cases++;
  }
  for(int i=0;i<2000;i++){
   VsAheadTiming t=new VsAheadTiming();long[] values=new long[1+r.nextInt(400)];
   for(int j=0;j<values.length;j++){values[j]=r.nextLong(20_000_000_000L);t.add(values[j]);}
   Arrays.sort(values);long p=values[(int)Math.ceil(values.length*.95)-1];check(t.count()==values.length);check(t.max()==values[values.length-1]);check(t.p95UpperNs()>=p&&t.p95UpperNs()<=t.max());
  }
  VsAheadTiming empty=new VsAheadTiming();check(empty.p95UpperNs()==0&&empty.max()==0);empty.add(-1);check(empty.max()==0);
  System.out.printf("PASS %d dense sections, %d histograms, scan visits %d vs %d%n",cases,2000,scan,old);
 }
}
