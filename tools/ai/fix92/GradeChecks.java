package com.yourname.radaraddon.campaign.city;

import java.lang.management.ManagementFactory;
import java.util.Arrays;

public class GradeChecks {
    private static final com.sun.management.ThreadMXBean meter =
            (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();

    public static void main(String[] args) {
        long oldBytes=0, newBytes=0;
        for (int test=0; test<65; test++) {
            int seed=test, r=test==64?481:4+test, pits=test%3==0?0:6;
            CityTerrain terrain = new CityTerrain() {
                public int ground(int x,int z) {
                    int h = x*7393 ^ z*193 ^ seed*101;
                    return 63 + ((h>>>5)&7) - (x%39==0 ? 28 : 0);
                }
                public int seaLevel(){return 64;}
                public int water(int x,int z) {
                    return seed%8==0 && seed!=64 ? 90 : seed%8==1 ? -128 : 64;
                }
                public boolean channel(int x,int z){return z==0;}
            };
            int cx=-15, cz=7;
            CityPlan plan=new CityPlan(cx,cz,r);
            for(int i=-r-12;i<=r+12;i+=3) plan.set(cx+i,80,cz+i,"stone");
            long a=meter.getCurrentThreadAllocatedBytes();
            var old=BeforeGrading.grade(terrain,cx,cz,r,8,.25,pits);
            long b=meter.getCurrentThreadAllocatedBytes();
            var now=CityGrading.grade(terrain,cx,cz,r,8,.25,pits);
            long c=meter.getCurrentThreadAllocatedBytes();
            assert Arrays.equals(old.level,now.level) && old.ponds.equals(now.ponds);
            var foot=plan.collectFootprint(now.x0,now.z0,now.n);
            for(long key:plan.footprint) assert foot.test(key);
            long d=meter.getCurrentThreadAllocatedBytes();
            int x=BeforeGrading.release(old,terrain,plan.footprint::contains,cx,cz,r,5);
            long e=meter.getCurrentThreadAllocatedBytes();
            int y=CityGrading.release(now,terrain,foot,cx,cz,r,5);
            long f=meter.getCurrentThreadAllocatedBytes();
            assert x==y && Arrays.equals(old.level,now.level);
            assert old.cut==now.cut && old.fill==now.fill && old.cutCols==now.cutCols && old.fillCols==now.fillCols;
            if(test==64) {oldBytes=b-a+e-d; newBytes=c-b+f-e;}
        }
        assert newBytes < oldBytes;
        System.out.println("PASS 65 grade/release pairs, radius 481 allocated bytes " + oldBytes + " -> " + newBytes);
    }
}
