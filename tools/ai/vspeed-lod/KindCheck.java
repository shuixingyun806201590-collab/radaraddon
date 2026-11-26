package com.yourname.radaraddon.vs2;
import java.util.*;
public class KindCheck {
 public static void main(String[] args){
  Random r=new Random(2711); long old=0, now=0; int cases=0;
  for(int palette: new int[]{1,2,4,8,16,64,256,4096}){
   long count=0;
   for(int trial=0;trial<200;trial++){
    Object[] states=new Object[palette]; IdentityHashMap<Object,Integer> map=new IdentityHashMap<>();
    for(int i=0;i<palette;i++){states[i]=new Object();map.put(states[i],r.nextInt(4));}
    Object[] voxels=new Object[4096];byte[] ref=new byte[4096];boolean same=true;
    for(int i=0;i<4096;i++){voxels[i]=states[trial%2==0?r.nextInt(palette):(i/64)%palette];ref[i]=map.get(voxels[i]).byteValue();if(ref[i]!=ref[0])same=false;}
    int[] calls={0};byte[] a=VsAheadKinds.classify(i->voxels[i],s->{calls[0]++;return map.get(s);});
    if(!Arrays.equals(a,same?new byte[]{ref[0]}:ref))throw new AssertionError("difference");
    Set<Object> unique=Collections.newSetFromMap(new IdentityHashMap<>());Collections.addAll(unique,voxels);
    if(calls[0]!=unique.size())throw new AssertionError("count");
    count+=calls[0];cases++;old+=4096;now+=calls[0];
   }
   System.out.printf("palette=%d old=4096 new_avg=%.2f%n",palette,count/200.0);
  }
  System.out.printf("PASS cases=%d voxels=%d classifier_calls=%d%n",cases,old,now);
 }
}
