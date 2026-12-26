package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.Participant;
import com.yourname.radaraddon.ai.coordination.RegionGoal;
import java.util.*;

/** Allocate a clicked waypoint once, never recompute from moving vehicles on the next scan. */
final class ArmorParking {
    private ArmorParking() {}

    // Two drivers may stop four blocks early. Keep five blocks clear after integer rounding.
    private static final double CLEARANCE=5+4+4+2;

    static Map<String,RegionGoal> assign(List<Participant> vehicles,RegionGoal goal,double width,double length) {
        int count=vehicles.size();
        if(count<2)return Map.of();
        List<Participant> order=new ArrayList<>(vehicles);
        order.sort(Comparator.comparing(Participant::key));
        double dx=0,dz=0;
        for(var u:order){dx+=goal.x()+.5-u.x();dz+=goal.z()+.5-u.z();}
        double distance=Math.hypot(dx,dz);
        final double fx=distance<.01?0:dx/distance,fz=distance<.01?1:dz/distance;
        // Keep left/right order and send vehicles already in front to the front row.
        int cols=count<=4?2:3,rows=(count+cols-1)/cols;
        order.sort(Comparator.comparingDouble((Participant u)->u.z()*fx-u.x()*fz).thenComparing(Participant::key));
        Map<String,RegionGoal> assigned=new HashMap<>();
        int start=0;
        for(int col=0;col<cols;col++){
            int n=rows-(col>=count%cols && count%cols!=0?1:0);
            var line=order.subList(start,start+n);
            line.sort(Comparator.comparingDouble((Participant u)->u.x()*fx+u.z()*fz).thenComparing(Participant::key));
            double side=(col-(cols-1)*.5)*(width+CLEARANCE);
            for(int i=0;i<n;i++){
                double along=(i-(n-1)*.5)*(length+CLEARANCE);
                assigned.put(line.get(i).key(),goal.shift((int)Math.round(fx*along-fz*side),(int)Math.round(fz*along+fx*side)));
            }
            start+=n;
        }
        return assigned;
    }
}
