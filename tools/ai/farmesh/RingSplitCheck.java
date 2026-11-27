package com.yourname.radaraddon.dhground;
import java.util.Arrays;
import java.util.Random;
public final class RingSplitCheck {
 private static long cases,keys;
 private static void compare(double x,double z,double[] radius) {
  long[] a=DhGroundRings.tiers(x,z,radius,true), b=DhGroundRings.tiers(x,z,radius,false);
  if(!Arrays.equals(a,b)) throw new AssertionError("mismatch: "+x+" "+z+" "+Arrays.toString(radius)+" "+a.length+" "+b.length);
  cases++;keys+=a.length;
 }
 public static void main(String[] args) {
  Random r=new Random(1302);
  for(int i=0;i<2400;i++) {
   int tiers=1+r.nextInt(9), from=r.nextInt(tiers), cells=8+r.nextInt(57);
   double x=r.nextDouble()*60000000-30000000,z=r.nextDouble()*60000000-30000000;
   if(i%4==0) { x=Math.floor(x/64)*64;z=Math.floor(z/64)*64; }
   if(i%4==1) { x=Math.nextUp(Math.floor(x/64)*64);z=Math.nextDown(Math.floor(z/64)*64); }
   if(i%4==2) { x=Math.floor(x/64)*64+32;z=Math.floor(z/64)*64+32; }
   compare(x,z,DhGroundRings.radii(tiers,from,cells));
  }
  for(int t=1;t<=9;t++) for(int f=0;f<t;f++) for(double x:new double[]{0,32,-32,64,-64,Math.nextUp(64.0),Math.nextDown(-64.0),29999999.5,-29999999.5}) {
   compare(x,-x,DhGroundRings.radii(t,f,32));
  }
  for(int i=0;i<300;i++) {
   int tiers=1+r.nextInt(9);double[] a=new double[tiers];
   for(int t=0;t<tiers;t++)a[t]=r.nextInt(4)==0?0:r.nextDouble()*DhGroundTile.size(t)*3;
   compare(r.nextDouble()*2048-1024,r.nextDouble()*2048-1024,a);
  }
  System.out.println(cases+" cases, "+keys+" ordered keys PASS");
 }
}
