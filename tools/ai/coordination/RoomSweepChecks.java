package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityTemplates;
import com.yourname.radaraddon.campaign.soldier.*;
import java.util.*;

/** Drives the real sweep and indoor tree without a Minecraft level. No fabricated entity or hit results. */
public final class RoomSweepChecks {
    private static final UUID A=new UUID(1,1),B=new UUID(1,2);
    private static HouseRooms house(){return HouseStairsChecks.survey(HouseStairsChecks.stack());}
    private static void report(RoomSweep q,UUID id,long now){
        RoomStep goal=q.assign(id,now);
        if(goal!=null)q.reached(id,goal);
    }
    private static void contested(){
        var map=house();
        var q=new RoomSweep();
        q.observe(map,0,true,Set.of());
        assert q.guarding() && q.assign(A,0)==null;
        q.observe(map,5,true,Set.of(73,64));
        assert !q.guarding() && q.floor()==1 && q.total()>1;
        RoomStep a=q.assign(A,5),b=q.assign(B,5);
        assert a!=b && a.y()==64 && b.y()==64;
        q.reached(B,a);
        assert q.progress()==0;
        q.reached(A,a);q.reached(A,a);
        assert q.progress()==1;
        q.observe(map,5,true,Set.of());
        assert !q.guarding() && q.floor()==1 && q.progress()==1;
        map=house();
        q.observe(map,10,true,Set.of(64,73));
        assert q.progress()==1 && q.assign(B,10)==map.get(b.cell());
        for(long now=15;now<220;now+=5){
            q.observe(map,now,true,Set.of(64,73));
            assert q.floor()==1 && !q.guarding();
            report(q,A,now);report(q,B,now);
        }
        boolean second=false,third=false;
        for(long now=220;now<=480;now+=5){
            q.observe(map,now,true,Set.of(73));
            assert !q.guarding();
            if(now<240)assert q.floor()==1;
            if(q.floor()==2)second=true;
            if(q.floor()==3){assert second;third=true;}
            report(q,A,now);report(q,B,now);
        }
        assert third && q.floor()==3;
        q.observe(map,485,true,Set.of(64,73));
        assert q.floor()==1 && q.progress()==0;
        for(long now=490;now<=600;now+=5){
            q.observe(map,now,false,Set.of());
            assert !q.guarding() && q.assign(A,now)==null;
        }
        for(long now=605;now<=980 && !q.guarding();now+=5){
            q.observe(map,now,true,Set.of());
            if(now<625)assert !q.guarding();
            report(q,A,now);
        }
        assert q.guarding() && q.floor()==0;
        q.observe(map,1000,true,Set.of(69));
        assert q.floor()==2 && !q.guarding();
        assert q.assign(B,1000).y()==69;
    }
    private static void release(){
        var map=house();
        var q=new RoomSweep();
        q.observe(map,0,true,Set.of(73));
        RoomStep old=q.assign(A,0);
        q.observe(map,15,true,Set.of(73));
        assert q.assign(B,15)==old;
        q.release(B);
        assert q.assign(A,15)==old;
        assert !q.yieldStalled(A,50);
        assert q.yieldStalled(A,95) && q.assign(B,95)==old;
        var other=new RoomSweep();
        other.observe(map,15,true,Set.of());
        assert other.guarding() && !q.guarding();
        for(long now=100;now<=175;now+=5){
            q.observe(map,now,true,Set.of());
            assert q.floor()==1 && !q.guarding():"time alone cannot complete a search";
        }
    }
    private static void disconnected(){
        var grid=HouseStairsChecks.stack();
        grid.put(-8,68,-8,"stone");
        HouseRooms map=HouseStairsChecks.survey(grid);
        var q=new RoomSweep();
        boolean warned=false;
        for(long now=0;now<150;now+=5){
            q.observe(map,now,true,Set.of(73));
            assert !q.guarding() && q.floor()==1;
            report(q,A,now);
            warned|=q.checkingBlocked();
        }
        assert warned;
        map=house();
        for(long now=150;now<420;now+=5){
            q.observe(map,now,true,Set.of(73));
            report(q,A,now);
        }
        assert q.floor()==3 && !q.guarding();
    }
    private static void rotation(){
        var map=house();
        var q=new RoomSweep();
        q.observe(map,0,true,Set.of(64));
        Set<RoomStep> first=Collections.newSetFromMap(new IdentityHashMap<>());
        boolean repeat=false;
        for(long now=0;now<=100;now+=5){
            q.observe(map,now,true,Set.of(64));
            RoomStep next=q.assign(A,now);
            if(now>0 && q.progress()==0)repeat=true;
            // The same doorway can be the first stop on different visits. Compare the entire route.
            if(!repeat)first.add(next);
            else if(!first.contains(next))return;
            q.reached(A,next);
        }
        throw new AssertionError("a contested floor never gets a different route");
    }
    private static int tower(CityTemplates.Template t){
        HouseRooms map=new HouseStairsChecks(new HouseGrid(t),(x,z)->x>=0 && x<t.w && z>=0 && z<t.d);
        int n=Integer.parseInt(t.name.replaceAll(".*[.]([0-9]+)f$","$1"));
        int top=(n-1)*4;
        var q=new RoomSweep();
        RoomStep position=map.entrance();
        int last=0,steps=0,seenAt=-1;
        for(int now=0;now<60000;now+=5){
            q.observe(map,now,true,seenAt<0 || now<seenAt+100?Set.of(top):Set.of());
            if(q.guarding()){
                assert seenAt>=0 && now>=seenAt+120 && last>=n;
                return steps;
            }
            assert q.floor()>=last && q.floor()<=last+1;
            last=q.floor();
            RoomStep next=q.assign(A,now);
            assert next!=null && !next.stair() && next!=map.entrance();
            if(position==next){
                q.reached(A,position);
                if(position.y()==top && seenAt<0)seenAt=now;
            }else{
                RoomStep before=position;
                position=q.next(position,next);
                assert position!=null && Math.abs(position.x()-before.x())+Math.abs(position.z()-before.z())==1;
                assert Math.abs(position.y()-before.y())<=1;
                steps++;
            }
        }
        throw new AssertionError(t.name+" stuck at "+q.status());
    }
    public static void main(String[] args){
        contested();release();disconnected();rotation();
        int towers=0,steps=0;
        for(var t:CityTemplates.kind("tower")){steps+=tower(t);towers++;}
        assert towers>=8;
        System.out.println("PASS occupancy, delayed clearance, changing floors, return, missing chunks, rotation, rescan, release and isolation");
        System.out.println("PASS "+towers+" towers with "+steps+" actual graph steps before window release");
    }
}
