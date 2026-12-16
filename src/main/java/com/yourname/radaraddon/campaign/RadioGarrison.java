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
        RoomStep next=order!=null && !station?order.next(here,goal):map.next(here,goal);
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
        long posts=team.stream().filter(FriendlySoldier::atWindow).count();
        if(!team.isEmpty() && ready==team.size()){
            boolean protectedGlass=team.stream().anyMatch(s->protectedWindows.contains(s.getUUID()));
            return "占领驻守 "+n+(posts>0?" · 窗位 "+posts:"")+(protectedGlass?" · 破窗受限":"");
        }
        boolean up=team.stream().anyMatch(s->s.getY()>h.doorY+1.5);
        return (up?"楼内移动 ":"进楼 ")+n+" · 就位 "+ready;
    }
}
