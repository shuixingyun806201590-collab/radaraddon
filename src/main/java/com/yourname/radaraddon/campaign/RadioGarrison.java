package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPlan.House;
import com.yourname.radaraddon.campaign.soldier.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Live occupation only. Sector ownership remains with the existing campaign simulation. */
final class RadioGarrison {
    private final Map<UUID,House> doors=new HashMap<>();
    private final RadioBuildings buildings;
    private final Map<String,RadioInterior> rooms=new HashMap<>(), rescans=new HashMap<>();
    private final Set<UUID> protectedWindows=new HashSet<>();
    RadioGarrison(RadioBuildings buildings){this.buildings=buildings;}
    private final Map<String,RoomQueue> queues=new HashMap<>();
    private final Map<UUID,String> issues=new HashMap<>();
    private static String key(House h){return h.doorX+"/"+h.doorY+"/"+h.doorZ;}
    private RoomQueue queue(House h){return queues.computeIfAbsent(key(h),k->new RoomQueue());}
    private final Map<UUID,Long> touched=new HashMap<>();
    private int remaining;
    void begin(){issues.clear();protectedWindows.clear();remaining=384;}
    private RadioInterior survey(ServerLevel l,House h,RoomQueue q,UUID id){
        long now=l.getGameTime();
        q.touch(id,now);
        String k=key(h);
        RadioInterior map=rooms.get(k);
        if(map!=null && now<map.refreshAt)return map;
        // Keep serving verified steps in the current tree until the entire replacement is ready.
        RadioInterior fresh=rescans.computeIfAbsent(k,it->new RadioInterior(l,h,buildings.index(h)));
        int count=fresh.advance(SoldierPathBudget.flood(now,Math.min(remaining,192)));
        SoldierPathBudget.usedFlood(now,count);
        remaining-=count;
        if(!fresh.ready())return map==null?fresh:map;
        q.refresh(fresh.posts());
        fresh.refreshAt=now+(fresh.incomplete()?40:400);
        rescans.remove(k);rooms.put(k,fresh);
        return fresh;
    }
    void finish(long now){
        queues.entrySet().removeIf(e->e.getValue().trim(now));
        rooms.keySet().retainAll(queues.keySet());
        rescans.keySet().retainAll(queues.keySet());
        touched.entrySet().removeIf(e->now-e.getValue()>100);
        doors.keySet().retainAll(touched.keySet());
    }
    private static boolean inside(Entity s,House h){
        return s.getY()>=h.doorY-1 && s.getY()<h.floor+Math.max(h.height,4)
            && !threshold(s,h)
            && RadioBuildings.contains(h,s.getBlockX(),s.getBlockZ());
    }
    private static boolean sheltered(ServerLevel l,Entity s,House h){
        var w=new SoldierWorld(l);
        return inside(s,h) && w.loaded(s.getBlockX(),s.getBlockZ()) && !w.open(s.getBlockX(),s.getBlockY(),s.getBlockZ());
    }
    boolean arrived(ServerLevel l,FriendlySoldier s,House h){
        var q=queues.get(key(h));
        int[] p=q==null?null:q.cell(s.getUUID());
        var map=rooms.get(key(h));
        if(p==null || map==null || !map.ready() || s.isPassenger() || !sheltered(l,s,h))return false;
        map.observe(q.sweep,l.getGameTime());
        if(!q.sweep.guarding())return false;
        RoomVisit t=q.trip(s.getUUID());
        if(t!=null)return t.active() && at(s,t.window.view(t.edge));
        RoomStep post=map.get(p);
        return post!=null && at(s,post) && map.valid(post)
            && (post.window()<0 || s.atWindow() || protectedWindows.contains(s.getUUID()));
    }
    private static boolean at(FriendlySoldier s,RoomStep p){
        return s.onGround() && s.distanceToSqr(p.x()+.5,p.y(),p.z()+.5)<.18;
    }
    boolean settled(ServerLevel l,List<FriendlySoldier> team,House h){
        return h!=null && !team.isEmpty() && team.stream().allMatch(s->arrived(l,s,h));
    }
    boolean leaving(FriendlySoldier s){return doors.containsKey(s.getUUID());}
    boolean exit(ServerLevel l,FriendlySoldier s,House target){
        UUID id=s.getUUID();
        House old=doors.get(id);
        if(old==null || target!=null && key(old).equals(key(target)))return false;
        if(!RadioBuildings.contains(old,s.getBlockX(),s.getBlockZ())){
            queue(old).release(id);doors.remove(id);touched.remove(id);return false;
        }
        long now=l.getGameTime();
        touched.put(id,now);
        RoomQueue q=queue(old);
        RoomVisit trip=q.trip(id);
        if(trip!=null && trip.stepping){
            RadioInterior map=survey(l,old,q,id);
            if(backInside(s,map,trip,now))return true;
        }
        q.sweep.release(id);q.vacate(id);
        boolean crossing=threshold(s,old);
        if(!crossing && s.distanceToSqr(old.doorX+.5,old.doorY,old.doorZ+.5)>2.25){
            q.passed(id);
            RadioInterior map=survey(l,old,q,id);
            if(!map.ready())stop(s,"查找楼梯",now);
            else if(map.entrance()!=null)walk(s,map,map.entrance(),now,null);
            else stop(s,map.incomplete()?"等待区块":"出口受阻",now);
            return true;
        }
        if(crossing)s.crossThreshold(now+8);
        boolean pass=q.pass(id,true,crossing,now);
        s.throughDoor(pass?outside(l,old):s.position(),now+12);
        if(!pass)issues.put(id,"等待出门");
        return true;
    }
    private static Vec3 outside(ServerLevel l,House h){
        var world=new SoldierWorld(l);
        for(int dy:new int[]{0,1,-1,-2,2})if(world.standable(h.outX,h.doorY+dy,h.outZ))
            return new Vec3(h.outX+.5,h.doorY+dy,h.outZ+.5);
        return new Vec3(h.outX+.5,h.doorY,h.outZ+.5);
    }
    private static boolean threshold(Entity s,House h){
        return s.getBlockX()==h.doorX && s.getBlockZ()==h.doorZ && Math.abs(s.getY()-h.doorY)<1.25;
    }
    private boolean stop(FriendlySoldier s,String reason,long now){
        issues.put(s.getUUID(),reason);
        s.throughDoor(s.position(),now+12);
        return false;
    }
    String reason(FriendlySoldier s){return issues.getOrDefault(s.getUUID(),"");}
    // Only a verified window assignment may modify glass. Exit and search share the same route follower.
    private boolean walk(FriendlySoldier s,RadioInterior map,RoomStep goal,long now,RoomSweep order){
        return walk(s,map,goal,now,order,order);
    }
    private boolean walk(FriendlySoldier s,RadioInterior map,RoomStep goal,long now,RoomSweep order,RoomSweep route){
        boolean station=order!=null && order.guarding();
        if(!(station?map.valid(goal):map.passable(goal))){
            map.refreshAt=Math.min(map.refreshAt,now+1);
            return stop(s,map.incomplete()?"等待区块":"楼内通路变化",now);
        }
        if(at(s,goal)){
            if(order!=null && !station)order.reached(s.getUUID(),goal);
            boolean watch=station && goal.window()>=0 && map.open(s,goal);
            if(station && goal.window()>=0 && !watch)protectedWindows.add(s.getUUID());
            s.walkRoom(goal,watch,false,now+12);
            return true;
        }
        int x=s.getBlockX(),y=(int)Math.floor(s.getY()+.51),z=s.getBlockZ();
        RoomStep here=map.get(x,y,z);
        if(here==null)here=map.get(x,y-1,z);
        if(here==null)here=map.get(x,y+1,z);
        if(here==null){
            // Rejoin locally after a shove. Never ask vanilla to cut across an unconnected storey.
            RoomStep back=map.rejoin(x,y,z);
            if(back==null || !map.passable(back)){
                map.refreshAt=Math.min(map.refreshAt,now+20);
                return stop(s,map.incomplete()?"等待区块":"楼梯不通",now);
            }
            s.throughDoor(new Vec3(back.x()+.5,back.y(),back.z()+.5),now+12);
            issues.put(s.getUUID(),"重寻楼梯");
            return true;
        }
        if(!station && order!=null && s.motion.stalled(now) && order.yieldStalled(s.getUUID(),now))
            return stop(s,"搜索换位",now);
        RoomStep next=route!=null && !station?route.next(here,goal):map.next(here,goal);
        if(next==null || !map.passable(next) || !map.passable(here)){
            map.refreshAt=Math.min(map.refreshAt,now+1);
            return stop(s,map.incomplete()?"等待区块":"楼内通路变化",now);
        }
        // Finish a corner before turning. Otherwise the mob's shoulders catch on the inner wall.
        if(next.x()==here.x() && Math.abs(s.getX()-x-.5)>.22 ||
           next.z()==here.z() && Math.abs(s.getZ()-z-.5)>.22)next=here;
        s.walkRoom(next,false,map.lowPass(here,next),now+12);
        return true;
    }
    private boolean backInside(FriendlySoldier s,RadioInterior map,RoomVisit t,long now){
        if(!t.stepping)return false;
        if(t.backAt<0)t.backAt=now;
        RoomWindow w=t.window;
        RoomStep base=map.get(w.x(),w.y(),w.z());
        if(base==null || !map.passable(base) || at(s,base) || now-t.backAt>45 ||
                Math.hypot(s.getX()-w.x()-.5,s.getZ()-w.z()-.5)>1.85 || Math.abs(s.getY()-w.y())>1.65){
            t.stepping=false;
            return false;
        }
        s.walkRoom(base,false,false,now+12);
        s.visitingWindow(null);
        return true;
    }
    private boolean withdraw(FriendlySoldier s,RadioInterior map,RoomQueue q,RoomVisit t,long now){
        if(backInside(s,map,t,now))return true;
        RoomWindow w=t.window;
        RoomStep base=map.get(w.x(),w.y(),w.z());
        if(q.sweep.guarding() && base!=null && (t.resting>=0 || at(s,base))){
            if(t.resting<0){
                t.resting=now;
                RoomStep back=map.get(w.x()-w.dx(),w.y(),w.z()-w.dz());
                if(back!=null && !back.stair() && back!=map.entrance() && q.unclaimed(back.cell()) && map.passable(back))
                    t.retreat=back.cell();
            }
            RoomStep back=t.retreat==null?base:map.get(t.retreat);
            if(now-t.resting<20 && back!=null && map.passable(back) &&
                    Math.hypot(s.getX()-back.x()-.5,s.getZ()-back.z()-.5)<=1.85 && Math.abs(s.getY()-back.y())<1.1){
                s.walkRoom(back,false,false,now+12);
                s.visitingWindow(null);
                return true;
            }
        }
        q.endVisit(s.getUUID(),now);
        return false;
    }
    private boolean visit(FriendlySoldier s,RadioInterior map,RoomQueue q,RoomVisit t,long now){
        RoomWindow w=t.window;
        RoomStep base=map.get(w.x(),w.y(),w.z());
        if(!t.returning && t.stalled(now,s.motion.stalled(now))){
            q.retryLater(w,now);
            t.returning=true;
        }
        if(!q.sweep.guarding() || q.cell(s.getUUID())==null || !map.usable(w,t.edge)
                || t.stepping && !map.opened(w) || t.active() && !t.edge && !map.paneOpen(w))t.returning=true;
        if(t.returning)return withdraw(s,map,q,t,now);
        if(!t.stepping && !at(s,base)){
            if(!walk(s,map,base,now,null,q.sweep)){
                q.retryLater(w,now);
                t.returning=true;
            }
            s.visitingWindow(null);
            return true;
        }
        if(!t.stepping && !t.active()){
            // Do not open a stale preview on arrival, even if the global budget ran out.
            if(!t.current(now)){
                s.walkRoom(base,false,false,now+12);s.visitingWindow(null);return true;
            }
            if(!map.open(s,w,t.edge)){
                protectedWindows.add(s.getUUID());
                t.returning=true;
                return withdraw(s,map,q,t,now);
            }
            if(t.edge)t.step(now);
        }
        RoomStep destination=w.view(t.edge);
        boolean arrived=s.onGround() && s.distanceToSqr(destination.x()+.5,destination.y(),destination.z()+.5)<.04;
        if(arrived)t.arrived(now,s.windowAnimation());
        s.walkRoom(destination,arrived,false,now+12);
        s.visitingWindow(arrived?t.focus:null);
        return true;
    }
    boolean enter(ServerLevel l,FriendlySoldier s,House h){
        long now=l.getGameTime();
        UUID id=s.getUUID();
        var w=new SoldierWorld(l);
        if(!w.loaded(h.doorX,h.doorZ) || !w.loaded(h.outX,h.outZ))return stop(s,"等待区块",now);
        RoomQueue q=queue(h);
        boolean in=inside(s,h),crossing=threshold(s,h);
        if(crossing)s.crossThreshold(now+8);
        if(in || crossing){doors.put(id,h);touched.put(id,now);}
        if(in)q.passed(id);
        RadioInterior map=survey(l,h,q,id);
        if(!map.ready())return stop(s,"查找楼梯",now);
        map.observe(q.sweep,now);
        if(q.sweep.guarding())map.watch.tick(q,now);
        RoomVisit trip=q.trip(id);
        if(trip!=null){
            if(!in && !trip.stepping)q.endVisit(id,now);
            else if(visit(s,map,q,trip,now))return true;
        }
        RoomStep goal;
        if(q.sweep.guarding()){
            int[] pos=q.reserve(id,map.posts(),now);
            if(pos==null){
                q.passed(id);
                return stop(s,map.posts().isEmpty()?"入口受阻":"楼内已满",now);
            }
            goal=map.get(q.offerWindow(id,map));
        }else{
            q.vacate(id);
            // Do not let a distant or delayed member reserve the only stop in a small room.
            boolean entered=in || crossing;
            goal=entered?q.sweep.assign(id,now):map.entrance();
            if(goal==null || !entered && !q.sweep.space()){
                q.passed(id);
                s.throughDoor(s.position(),now+12);
                return true;
            }
        }
        if(in)return walk(s,map,goal,now,q.sweep);
        Vec3 out=outside(l,h);
        double d=s.distanceToSqr(h.doorX+.5,h.doorY,h.doorZ+.5);
        if(!crossing && d>16 && s.distanceToSqr(out)>2.25 && d>out.distanceToSqr(h.doorX+.5,h.doorY,h.doorZ+.5)){
            q.passed(id);
            s.throughDoor(out,now+12);
        }else if(!q.pass(id,false,crossing,now)){
            issues.put(id,"等待进门");
            s.throughDoor(s.position(),now+12);
        }else{
            doors.put(id,h);touched.put(id,now);
            if(crossing)return walk(s,map,goal,now,q.sweep);
            RoomStep entry=map.entrance();
            s.throughDoor(new Vec3(entry.x()+.5,entry.y(),entry.z()+.5),now+12);
        }
        return true;
    }
    String state(ServerLevel l,List<FriendlySoldier> team,House h,boolean blocked){
        if(h==null)return "等待建筑数据";
        long count=team.stream().filter(s->!s.isPassenger() && sheltered(l,s,h)).count();
        long ready=team.stream().filter(s->arrived(l,s,h)).count();
        String n=count+"/"+team.size();
        var map=rooms.get(key(h));
        var q=queues.get(key(h));
        if(map!=null && q!=null && !q.sweep.guarding()){
            if(map.disconnected && q.sweep.checkingBlocked())return "楼层不通 · 复查中";
            for(var s:team)if(reason(s).equals("楼梯不通"))return "楼梯不通 · "+q.sweep.floor()+"层";
            return q.sweep.status();
        }
        if(blocked){
            for(var s:team)if(!reason(s).isEmpty() && !reason(s).endsWith("门"))return reason(s)+" "+n;
            return "通行受阻 "+n;
        }
        if(q!=null){
            int walking=0,watching=0,back=0;
            for(var s:team){
                RoomVisit t=q.trip(s.getUUID());
                if(t==null)continue;
                if(t.returning)back++;
                else if(t.active())watching++;
                else walking++;
            }
            if(walking+watching+back>0)return "驻楼 "+n+(walking>0?" 换窗 "+walking:"")+
                (watching>0?" 窗边 "+watching:"")+(back>0?" 回撤 "+back:"");
        }
        long posts=team.stream().filter(FriendlySoldier::atWindow).count();
        if(!team.isEmpty() && ready==team.size()){
            boolean protectedGlass=team.stream().anyMatch(s->protectedWindows.contains(s.getUUID()));
            return "占领驻守 "+n+(posts>0?" · 窗位 "+posts:"")+(protectedGlass?" · 破窗受限":"");
        }
        boolean up=team.stream().anyMatch(s->s.getY()>h.doorY+1.5);
        return (up?"楼内移动 ":"进楼 ")+n+" · 就位 "+ready;
    }
}
