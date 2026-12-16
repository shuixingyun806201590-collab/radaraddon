package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectFlightScan;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Same 16 chunks, 4 accepted per tick. Count delay to each of the four
 * closest to the projected path, including negative coordinates and cut pages. */
public final class RouteHandoffChecks {
    static double side(long key, double x, double z, double hx, double hz) {
        return Math.abs((DhGroundObjectChunk.x(key)*16.0+8-x)*hz
                -(DhGroundObjectChunk.z(key)*16.0+8-z)*hx);
    }

    public static void main(String[] args) {
        var supply=new DhGroundObjectSupply();
        var flight=new DhGroundObjectFlightScan();
        int before=0, after=0, total=0;
        for (int angle=0;angle<360;angle+=15) for(int off=-24;off<=24;off+=8) {
            double hx=Math.cos(Math.toRadians(angle)), hz=Math.sin(Math.toRadians(angle));
            double x=-160-448*hx-off*hz, z=96-448*hz+off*hx;
            flight.position(x-15*hx,z-15*hz,false);
            flight.position(x,z,true);
            List<Long> original=new ArrayList<>();
            for(int i=0;i<16;i++) original.add(DhGroundObjectChunk.key(-12+(i>>2),4+(i&3)));
            var sorted=new ArrayList<>(original);
            supply.firstOnRoute(sorted,flight,x,z);
            assert sorted.size()==16 && new HashSet<>(sorted).equals(new HashSet<>(original));
            var nearest=new ArrayList<>(original);
            nearest.sort(java.util.Comparator.comparingDouble(k->side(k,x,z,hx,hz)));
            // Compare rows by distance. Equal-distance cells have no priority over one another.
            for(int i=0;i<4;i++) {
                long k=nearest.get(i);
                before+=original.indexOf(k)/4;
                after+=sorted.indexOf(k)/4;
                total++;
            }
            var partial=new ArrayList<>(original.subList(2,11));
            supply.firstOnRoute(partial,flight,x,z);
            assert partial.size()==9 && new HashSet<>(partial).equals(new HashSet<>(original.subList(2,11)));
            flight.position(x+15*hx,z+15*hz,false);
            var stopped=new ArrayList<>(original);
            supply.firstOnRoute(stopped,flight,x,z);
            assert stopped.equals(original);
            flight.position(x,z,true);
            supply.firstOnRoute(stopped,flight,x,z);
            assert stopped.equals(original);
        }
        assert after * 2 < before;
        System.out.printf("centre four, n=%d total waiting ticks %d -> %d, mean %.3f -> %.3f%n",
                total,before,after,(double)before/total,(double)after/total);
    }
}
