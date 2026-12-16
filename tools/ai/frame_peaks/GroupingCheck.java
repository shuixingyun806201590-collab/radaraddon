package com.yourname.radaraddon.dhground.client;

import java.util.HashMap;
import java.util.Map;

public class GroupingCheck {
    public static void main(String[] args) {
        Map<Long,String> seen = new HashMap<>();
        for (int origin : new int[]{0,-30_000_000,30_000_000}) {
            for (int x=origin-48;x<origin+48;x++) for (int z=origin-48;z<origin+48;z++) {
                for (int lane=0;lane<=2;lane++) {
                    int width=lane==1 ? 4:2, depth=lane==2 ? 2:4;
                    long key=lane==2 ? DhGroundPartGrouping.detailed(x,z) : DhGroundPartGrouping.key(x,z,lane==1);
                    String id=lane+"/"+Math.floorDiv(x,width)+"/"+Math.floorDiv(z,depth);
                    String old=seen.putIfAbsent(key,id);
                    if (old!=null && !old.equals(id)) throw new AssertionError(id+" "+old);
                }
            }
        }
        if (seen.size()!=12096) throw new AssertionError(seen.size());
        System.out.println("PASS 82944 grouping checks and distinct layouts");
    }
}
