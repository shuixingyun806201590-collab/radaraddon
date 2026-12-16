package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** One building scan for all residents. A preview only authorizes a walk to a window. */
final class RadioWindowWatch {
    private final RadioInterior map;
    private long updated=-1,nextSearch;
    private int cursor,remaining;
    private final Map<UUID,Integer> offsets=new HashMap<>();
    private static final int LIMIT=8;
    RadioWindowWatch(RadioInterior map){this.map=map;}

    private boolean outside(SiegeSoldier mob){
        return mob.isAlive() && !mob.isRemoved() && !mob.isPassenger() &&
            SoldierSide.hostile(SoldierSide.FRIENDLY,mob.side()) && !map.insideBuilding(mob);
    }
    private static Vec3 point(SiegeSoldier mob){
        return mob.position().add(0,mob.getBbHeight()*.62,0);
    }
    private static double eye(FriendlySoldier s){return Math.max(1.4,s.getEyeHeight());}
    private static double range(FriendlySoldier s){return SoldierKind.RANGE[s.kind()];}
    private static Vec3 position(RoomWindow w,boolean edge,double eye){
        return new Vec3(w.x()+.5+(edge?w.dx():0),w.y()+eye+(edge?w.sill():0),w.z()+.5+(edge?w.dz():0));
    }
    private boolean ray(long now){
        if(remaining<=0 || !SoldierPathBudget.ray(now,1)){remaining=0;return false;}
        remaining--;
        return true;
    }
    private void check(RoomVisit t,FriendlySoldier s,long now){
        if(!(map.level.getEntity(t.focus) instanceof SiegeSoldier mob) || !outside(mob)){
            t.returning=true;return;
        }
        Vec3 aim=point(mob);
        RoomWindow w=t.window;
        Vec3 from=position(w,t.edge,eye(s));
        double f=w.fraction(t.edge,eye(s),aim.x,aim.y,aim.z);
        boolean ok=f>0 && from.distanceToSqr(aim)<=range(s)*range(s) && map.usable(w,t.edge);
        if(ok){
            if(!ray(now)){t.update(now,false,s.windowAnimation());return;}
            ok=SoldierBrainGoal.windowVisible(map.level,from.lerp(aim,f),aim);
        }
        t.update(now,ok,s.windowAnimation());
    }

    void tick(RoomQueue q,long now){
        if(updated==now || map.windows.isEmpty())return;
        updated=now;remaining=LIMIT;
        List<FriendlySoldier> ready=new ArrayList<>();
        double radius=0;
        for(UUID id:q.assigned()){
            if(!(map.level.getEntity(id) instanceof FriendlySoldier s) || !s.isAlive() || s.isPassenger())continue;
            RoomVisit t=q.trip(id);
            if(t!=null){
                if(!t.returning)check(t,s,now);
            }else if(now>=nextSearch && q.available(id,now) && !SoldierKind.launcher(s.kind()) &&
                    map.bounds.contains(s.position()) && map.get(s.getBlockX(),s.getBlockY(),s.getBlockZ())!=null){
                ready.add(s);radius=Math.max(radius,range(s));
            }
        }
        if(ready.isEmpty() || remaining<=2)return;
        nextSearch=now+5;
        var nearby=map.level.getEntitiesOfClass(SiegeSoldier.class,map.bounds.inflate(radius+2),this::outside);
        if(nearby.isEmpty()){offsets.clear();nextSearch=now+10;return;}
        if(offsets.size()>128)offsets.clear();
        // Rotate contacts as well as panes. A blocked facade must not hide the next one forever.
        for(int n=0;n<nearby.size();n++){
            cursor=Math.floorMod(cursor,nearby.size());
            SiegeSoldier mob=nearby.get(cursor++);
            if(q.watching(mob.getUUID()))continue;
            select(q,ready,mob,now);
            break;
        }
    }

    private void select(RoomQueue q,List<FriendlySoldier> ready,SiegeSoldier mob,long now){
        UUID focus=mob.getUUID();
        Vec3 aim=point(mob);
        List<RoomView> views=new ArrayList<>();
        for(RoomWindow w:map.windows){
            RoomView inside=null,edge=null;
            for(FriendlySoldier s:ready){
                inside=RoomView.offer(inside,q,w,false,s.getUUID(),s.getX(),s.getY(),s.getZ(),eye(s),range(s),
                    aim.x,aim.y,aim.z);
                if(w.tall())edge=RoomView.offer(edge,q,w,true,s.getUUID(),s.getX(),s.getY(),s.getZ(),eye(s),range(s),
                    aim.x,aim.y,aim.z);
            }
            if(inside!=null)views.add(inside);
            if(edge!=null)views.add(edge);
        }
        RoomView v=RoomView.choose(views,offsets,focus,option->{
            if(!ray(now) || !map.usable(option.window(),option.edge()))return false;
            Vec3 from=position(option.window(),option.edge(),option.eye());
            return SoldierBrainGoal.windowVisible(map.level,from.lerp(aim,option.fraction()),aim);
        },()->remaining>0);
        if(v!=null)q.visit(v.member(),new RoomVisit(focus,v.window(),v.edge(),now),now);
    }
}
