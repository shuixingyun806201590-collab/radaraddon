package com.yourname.radaraddon.dhground.client;
public class HighAirTest {
    static int n;
    static void check(boolean b) {n++; if(!b) throw new AssertionError("assertion "+n);}
    public static void main(String[] args) {
        boolean off=Boolean.getBoolean("radar.farmesh.noHighAir");
        float prev=0;
        for(int h=0;h<=100000;h+=25){float w=DhGroundHighAir.weight(h),s=DhGroundHighAir.skyWeight(h);check(w>=prev&&w<=1&&s>=0&&s<=1);if(off)check(w==0&&s==0);prev=w;}
        check(DhGroundHighAir.weight(Double.NaN)==0);check(DhGroundHighAir.weight(2500)==0);check(DhGroundHighAir.weight(35000)==(off?0:1));
        float[] fog={.65f,.78f,.92f};
        check(DhGroundHighAir.dryDay(Math.PI,1)==0);check(DhGroundHighAir.dryDay(0,0)==0);check(DhGroundHighAir.dryDay(0,1)==1);
        check(DhGroundHighAir.sunKeep(1,1,.5)==0);check(DhGroundHighAir.sunKeep(1,0,.5)==1);check(DhGroundHighAir.sunKeep(-1,1,.5)==1);
        for(int h:new int[]{2500,5000,8000,12000,35000,100000})for(double dip:new double[]{0,.15,.45})for(int e=-90;e<=90;e++)for(float day:new float[]{0,.5f,1}){float[] c=DhGroundHighAir.skyRow(h,Math.toRadians(e),dip,fog,1,day);for(float v:c)check(Float.isFinite(v)&&v>=0&&v<=1);if(day==0&&Math.toRadians(e)+dip>=Math.toRadians(13))check(c[3]==0);}
        float[] a=DhGroundHighAir.skyRow(8000,1,.15,fog,1,1),b=DhGroundHighAir.skyRow(35000,1,.15,fog,1,1);check(b[0]<a[0]&&b[1]<a[1]&&b[2]<a[2]);
        System.out.println("PASS "+n+" assertions, rollback="+off);
    }
}
