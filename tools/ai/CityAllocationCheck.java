package com.yourname.radaraddon.campaign.city;

import java.lang.management.ManagementFactory;
import java.util.Arrays;

public class CityAllocationCheck {
    public static void main(String[] args) {
        var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        for (String arg:args) {
            int r=Integer.parseInt(arg), n=CityHeights.span(r);
            int x=-12037, z=14281;
            CityHeights h=new CityHeights(x-n/2,z-n/2,n,63);
            Arrays.fill(h.ground,70);
            for(int dz=-r;dz<=r;dz++) h.reserveRoad(x+r-25+dz/12,z+dz,7,x+r+12,z);
            CityParams p=new CityParams();
            p.radius=r;
            p.capital=CityParams.capitalRadius(r);
            long bytes=bean.getThreadAllocatedBytes(Thread.currentThread().getId()),start=System.nanoTime();
            var plan=CityPlanner.plan(h,p,x,z,x-r-12,z,70,1234L);
            long elapsed=System.nanoTime()-start;
            bytes=bean.getThreadAllocatedBytes(Thread.currentThread().getId())-bytes;
            long[] hash={1};
            plan.forEach((a,b,c,id)->{
                hash[0]=hash[0]*31+a;
                hash[0]=hash[0]*31+b;
                hash[0]=hash[0]*31+c;
                hash[0]=hash[0]*31+id.hashCode();
            });
            if(plan.size()==0)throw new AssertionError(plan.log);
            System.out.printf("r=%d blocks=%d houses=%d streets=%d hash=%016x allocatedMiB=%d ms=%d%n",
                    r,plan.size(),plan.houses.size(),plan.streets.size(),hash[0],bytes>>20,elapsed/1000000);
        }
    }
}
