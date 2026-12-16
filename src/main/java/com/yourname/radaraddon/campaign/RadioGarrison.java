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
    private final Map<String,List<int[]>> rooms=new HashMap<>();
    private final Map<String,RoomQueue> queues=new HashMap<>();
    private final Map<UUID,String> issues=new HashMap<>();
    private static String key(House h){return h.doorX+"/"+h.doorY+"/"+h.doorZ;}
    private RoomQueue queue(House h){return queues.computeIfAbsent(key(h),k->new RoomQueue());}
    private final Map<UUID,Long> touched=new HashMap<>();
    private long refresh;
    void begin(){issues.clear();}
    void finish(long now){
        queues.entrySet().removeIf(e->e.getValue().trim(now));
        rooms.keySet().retainAll(queues.keySet());
        touched.entrySet().removeIf(e->now-e.getValue()>100);
        doors.keySet().retainAll(touched.keySet());
    }
    private static boolean inside(Entity s,House h){
        return s.getY()>=h.doorY-1 && s.getY()<h.floor+Math.max(h.height,4)
            && (s.getBlockX()!=h.doorX || s.getBlockZ()!=h.doorZ)
            && RadioBuildings.contains(h,s.getBlockX(),s.getBlockZ());
    }
    private static boolean sheltered(ServerLevel l,Entity s,House h){
        var w=new SoldierWorld(l);
        return inside(s,h) && w.loaded(s.getBlockX(),s.getBlockZ()) && !w.open(s.getBlockX(),s.getBlockY(),s.getBlockZ());
    }
    boolean arrived(ServerLevel l,FriendlySoldier s,House h){
        var q=queues.get(key(h));
        int[] p=q==null?null:q.cell(s.getUUID());
        return p!=null && !s.isPassenger() && sheltered(l,s,h)
            && s.distanceToSqr(p[0]+.5,p[1],p[2]+.5)<.64 && new SoldierWorld(l).standable(p[0],p[1],p[2]);
    }
    boolean settled(ServerLevel l,List<FriendlySoldier> team,House h){
        return h!=null && !team.isEmpty() && team.stream().allMatch(s->arrived(l,s,h))
            && !SiegeInfantry.present(l,s->sheltered(l,s,h));
    }
    boolean leaving(FriendlySoldier s){return doors.containsKey(s.getUUID());}
    boolean exit(ServerLevel l,FriendlySoldier s,House target){
        UUID id=s.getUUID();
        House old=doors.get(id);
        if(old==null || target!=null && key(old).equals(key(target)))return false;
        if(!RadioBuildings.contains(old,s.getBlockX(),s.getBlockZ())){
            queue(old).release(id);doors.remove(id);touched.remove(id);return false;
        }
        touched.put(id,l.getGameTime());
        if(threshold(s,old))s.crossThreshold(l.getGameTime()+8);
        boolean pass=queue(old).pass(id,true,threshold(s,old),l.getGameTime());
        s.throughDoor(pass?outside(l,old):s.position(),l.getGameTime()+12);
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
        return s.getBlockX()==h.doorX && s.getBlockZ()==h.doorZ;
    }
    private boolean stop(FriendlySoldier s,String reason,long now){
        issues.put(s.getUUID(),reason);
        s.throughDoor(s.position(),now+12);
        return false;
    }
    String reason(FriendlySoldier s){return issues.getOrDefault(s.getUUID(),"");}
    boolean enter(ServerLevel l,FriendlySoldier s,House h){
        long now=l.getGameTime();
        if(now>=refresh){rooms.clear();refresh=now+40;}
        UUID id=s.getUUID();
        var w=new SoldierWorld(l);
        if(!w.loaded(h.doorX,h.doorZ) || !w.loaded(h.outX,h.outZ))return stop(s,"等待区块",now);
        RoomQueue q=queue(h);
        boolean in=inside(s,h),crossing=threshold(s,h);
        if(crossing)s.crossThreshold(now+8);
        if(in || crossing){doors.put(id,h);touched.put(id,now);}
        var cells=rooms.computeIfAbsent(key(h),k->{
            var valid=HouseRooms.find(w,h.doorX,h.doorY,h.doorZ,(x,z)->RadioBuildings.contains(h,x,z));
            q.refresh(valid);
            return valid;
        });
        int[] pos=q.reserve(id,cells,now);
        if(pos==null){
            q.passed(id);
            return stop(s,cells.isEmpty()?"入口受阻":"楼内已满",now);
        }
        Vec3 goal=new Vec3(pos[0]+.5,pos[1],pos[2]+.5);
        if(in)q.passed(id);
        else{
            Vec3 out=outside(l,h);
            double d=s.distanceToSqr(h.doorX+.5,h.doorY,h.doorZ+.5);
            if(!crossing && d>16 && s.distanceToSqr(out)>2.25 && d>out.distanceToSqr(h.doorX+.5,h.doorY,h.doorZ+.5)){
                q.passed(id);goal=out;
            }else if(!q.pass(id,false,crossing,now)){
                issues.put(id,"等待进门");goal=s.position();
            }else{
                doors.put(id,h);touched.put(id,now);
            }
        }
        s.throughDoor(goal,now+12);
        return true;
    }
    String state(ServerLevel l,List<FriendlySoldier> team,House h,boolean blocked){
        if(h==null)return "等待建筑数据";
        long count=team.stream().filter(s->!s.isPassenger() && sheltered(l,s,h)).count();
        long ready=team.stream().filter(s->arrived(l,s,h)).count();
        String n=count+"/"+team.size();
        if(count>0 && SiegeInfantry.present(l,s->sheltered(l,s,h)))return "楼内争夺 "+n;
        if(blocked){
            for(var s:team)if(!reason(s).isEmpty() && !reason(s).endsWith("门"))return reason(s)+" "+n;
            return "通行受阻 "+n;
        }
        if(!team.isEmpty() && ready==team.size())return "占领驻守 "+n;
        return "进楼 "+n+" · 就位 "+ready;
    }
}
