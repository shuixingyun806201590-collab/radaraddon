package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.SquadThreatMemory.Contact;
import com.yourname.radaraddon.campaign.TacticalBuildingScorer;
import com.yourname.radaraddon.campaign.city.CityPlan.House;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

final class BuildingBreachCoordinator {
    private final List<Integer> slots=new ArrayList<>();
    House target;
    HouseRooms rooms;
    private RoomStep goal,landing;
    private int floor;
    private long resume,second,entered,deadline;
    private boolean spent;
    private record ThrowIntent(int member,int targetFloor,int fuseTicks,Vec3 at){}
    private ThrowIntent intent;

    void update(ServerLevel l,int town,List<SoldierMob> members,Contact mark,long now){
        if(target!=null && (now>=deadline || mark!=null && mark.house()!=null && mark.house()!=target
                && now>resume && intent==null)){
            rooms=null;target=null;goal=landing=null;slots.clear();intent=null;
        }
        if(target==null){
            if(mark==null || mark.house()==null || mark.confidence(now)<.5)return;
            target=mark.house();floor=mark.floorIndex();rooms=TacticalBuildingScorer.rooms(l,town,target);
            if(rooms==null){target=null;return;}
            deadline=now+540;resume=second=entered=0;spent=false;
        }
        slots.removeIf(id->members.stream().noneMatch(m->m.getId()==id && eligible(m)));
        if(intent!=null && (slots.size()<2 || slots.get(1)!=intent.member))intent=null;
        if(!rooms.ready()){rooms.advance(56);if(!rooms.ready())return;}
        if(rooms.entrance()==null || rooms.floorCells().isEmpty()){deadline=now;return;}
        if(goal==null)select(mark);
        if(goal==null){deadline=now;return;}
        for(var m:members)if(eligible(m) && !slots.contains(m.getId()) && near(m) && slots.size()<6)
            slots.add(m.getId());
        if(slots.size()>2 && !spent && intent==null){
            for(int i=1;i<slots.size();i++){
                int id=slots.get(i);
                if(members.stream().anyMatch(m->m.getId()==id && m.hasGrenadeKit() && m.grenadeState().ready(now))){
                    Collections.swap(slots,i,1);break;
                }
            }
        }
        if(now<resume || intent!=null || slots.isEmpty())return;
        for(var m:members){
            if(m.getId()==slots.get(0) && m.position().distanceToSqr(at(goal))<5){
                if(entered==0)entered=now;
                if(now-entered>=40 && (mark==null || mark.house()!=target || now-mark.lastObservedTick()>40)){
                    floor++;entered=0;spent=false;goal=landing=null;select(null);
                    if(goal==null)deadline=now;
                }
                return;
            }
        }
    }

    private void select(Contact mark){
        double best=Double.MAX_VALUE;
        for(RoomStep p:rooms.floorCells()){
            int n=Math.max(0,(p.y()-target.doorY)/3);
            if(n<floor)continue;
            double score=(n-floor)*10000+(mark==null?-p.depth():at(p).distanceToSqr(mark.position()));
            if(score<best){best=score;goal=p;}
        }
        if(goal==null)return;
        landing=goal;
        while(landing.previous()!=null && landing.y()>=goal.y()-1 && landing.depth()>1)landing=landing.previous();
        if(floor==0)landing=rooms.entrance();
    }
    static boolean eligible(SoldierMob m){
        return m.kind()==SoldierKind.RIFLE && m.kit()!=3 && !m.bionicKit()
            && (m.kit()==1 || m.kit()==2 || m.member()<3 || m.hasGrenadeKit() && (m.member()&1)==1);
    }
    boolean near(SoldierMob m){
        return m.position().distanceToSqr(target.doorX+.5,target.doorY,target.doorZ+.5)<25
            || rooms.get(m.getBlockX(),m.getBlockY(),m.getBlockZ())!=null;
    }
    static Vec3 at(RoomStep p){return new Vec3(p.x()+.5,p.y(),p.z()+.5);}
    static RoomStep back(RoomStep p,int count){
        while(count-->0 && p.previous()!=null)p=p.previous();
        return p;
    }
    static RoomStep here(HouseRooms rooms,SoldierMob m){
        RoomStep p=rooms.get(m.getBlockX(),m.getBlockY(),m.getBlockZ());
        return p!=null?p:rooms.rejoin(m.getBlockX(),m.getBlockY(),m.getBlockZ());
    }
    static Vec3 step(HouseRooms rooms,SoldierMob m,RoomStep end){
        RoomStep p=here(rooms,m);
        if(p==null)return at(rooms.entrance());
        RoomStep next=rooms.next(p,end);
        return at(next==null?end:next);
    }
    Vec3 travel(SoldierMob m,long now){
        int rank=slots.indexOf(m.getId());
        if(rank<0 || goal==null)return new Vec3(target.doorX+.5,target.doorY,target.doorZ+.5);
        boolean waiting=intent!=null || now<resume || rank>0 && now<second;
        RoomStep p=waiting?back(landing,rank==0?3:rank==1?0:rank+2):back(goal,rank);
        return step(rooms,m,p);
    }
    Vec3 watch(SoldierMob m){
        int rank=slots.indexOf(m.getId());
        if(rank<0 || goal==null)return null;
        RoomStep p=here(rooms,m);
        if(p==null)return at(rooms.entrance()).add(0,1.4,0);
        RoomStep a=rooms.next(p,goal);
        if(a==null)return at(goal).add(0,1.3,0);
        Vec3 look=at(a).subtract(at(p));
        if(rank>0)look=new Vec3(-look.z,0,look.x).scale(rank%2==1?1:-1);
        return at(p).add(0,1.4,0).add(look.scale(2));
    }
    Vec3 order(SoldierMob m,Contact mark,long now){
        if(goal==null || spent || now<resume || slots.size()<2 || slots.get(1)!=m.getId()
                || mark==null || mark.house()!=target || mark.floorIndex()!=floor || mark.confidence(now)<.65
                || !m.hasGrenadeKit() || !m.grenadeState().ready(now)
                || m.distanceToSqr(at(landing))>25)return null;
        return at(goal).add(0,.12,0);
    }
    void announce(SoldierMob m,Vec3 point){
        intent=new ThrowIntent(m.getId(),floor,SoldierGrenadeBallistics.FUSE,point);
    }
    boolean pending(SoldierMob m){return intent!=null && intent.member==m.getId();}
    void cancel(SoldierMob m){if(pending(m))intent=null;}
    void release(long now){
        if(intent==null)return;
        resume=now+intent.fuseTicks+6;second=resume+4;spent=true;intent=null;
        deadline=Math.max(deadline,second+120);
    }
    long transition(long now){
        return intent!=null?-1:now<resume?resume:now<second?second:0;
    }
    boolean hold(long now){return intent!=null || now<resume;}
}
