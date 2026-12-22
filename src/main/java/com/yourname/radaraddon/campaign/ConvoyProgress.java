package com.yourname.radaraddon.campaign;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Per-hull forward progress. Never persisted: restart and intentional waits have a fresh grace period. */
final class ConvoyProgress {
    enum Action { DRIVE, BACK_OUT, CHECK_ROAD }
    private int high=-1;
    private long since, retry;
    void reset(){high=-1;}
    Action update(long now,int sample,double speed,boolean canRelocate){
        // A truck rolling backwards or oscillating over the same few samples has not advanced.
        if(high<0 || sample>=high+5 || now<since){
            high=sample;since=now;retry=now+120;
        }
        if(now<retry || !(speed<.65))return Action.DRIVE;
        retry=now+160;
        if(canRelocate && now-since>=600)return Action.CHECK_ROAD;
        return Action.BACK_OUT;
    }
    static Vec3 pose(Vec3 road,AABB hull,Vec3 center){
        if(!hull.contains(center) || !(hull.getXsize()>0 && hull.getXsize()<=20
                && hull.getZsize()>0 && hull.getZsize()<=20 && hull.getYsize()>0 && hull.getYsize()<=10))return null;
        return road.add(0,.1+center.y-hull.minY,0);
    }
    static boolean eligible(int mission,int sample,int size,int ahead,long now,long hit){
        return mission!=-1 && sample+64<size && (ahead<0 || ahead>sample+100)
                && (hit<0 || now-hit>600);
    }
}
