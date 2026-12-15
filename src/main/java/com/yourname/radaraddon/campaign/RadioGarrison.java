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
    private final Map<House,List<int[]>> rooms=new HashMap<>();
    private final Map<House,Integer> slots=new HashMap<>();
    private final Map<UUID,Long> touched=new HashMap<>();
    private long refresh;
    void begin(){slots.clear();}
    void finish(long now){
        touched.entrySet().removeIf(e->now-e.getValue()>100);
        doors.keySet().retainAll(touched.keySet());
    }
    private static boolean inside(Entity s,House h){
        return s.getY()>=h.doorY-1 && s.getY()<h.floor+Math.max(h.height,4)
            && (s.getBlockX()!=h.doorX || s.getBlockZ()!=h.doorZ)
            && RadioBuildings.contains(h,s.getBlockX(),s.getBlockZ());
    }
    private static boolean sheltered(ServerLevel l,Entity s,House h){
        return inside(s,h) && !new SoldierWorld(l).open(s.getBlockX(),s.getBlockY(),s.getBlockZ());
    }
    boolean settled(ServerLevel l,List<FriendlySoldier> team,House h){
        return h!=null && !team.isEmpty() && team.stream().allMatch(s->!s.isPassenger() && sheltered(l,s,h))
            && !SiegeInfantry.present(l,s->sheltered(l,s,h));
    }
    boolean leaving(FriendlySoldier s){return doors.containsKey(s.getUUID());}
    boolean exit(ServerLevel l,FriendlySoldier s,House target){
        UUID id=s.getUUID();
        House old=doors.get(id);
        if(old==null || old==target)return false;
        if(!RadioBuildings.contains(old,s.getBlockX(),s.getBlockZ())){
            doors.remove(id);return false;
        }
        touched.put(id,l.getGameTime());
        s.throughDoor(outside(l,old),l.getGameTime()+12);
        return true;
    }
    private static Vec3 outside(ServerLevel l,House h){
        var world=new SoldierWorld(l);
        for(int dy:new int[]{0,1,-1,-2,2})if(world.standable(h.outX,h.doorY+dy,h.outZ))
            return new Vec3(h.outX+.5,h.doorY+dy,h.outZ+.5);
        return new Vec3(h.outX+.5,h.doorY,h.outZ+.5);
    }
    boolean enter(ServerLevel l,FriendlySoldier s,House h){
        long now=l.getGameTime();
        if(now>=refresh){rooms.clear();refresh=now+40;}
        List<int[]> cells=rooms.computeIfAbsent(h,k->HouseRooms.find(new SoldierWorld(l),k.doorX,k.doorY,k.doorZ,
            (x,z)->RadioBuildings.contains(k,x,z)));
        int index=slots.merge(h,1,Integer::sum)-1;
        boolean in=RadioBuildings.contains(h,s.getBlockX(),s.getBlockZ());
        if(in){doors.put(s.getUUID(),h);touched.put(s.getUUID(),now);}
        if(index>=cells.size()){
            s.throughDoor(in?s.position():outside(l,h),now+12);
            return false;
        }
        int[] pos=cells.get(index);
        Vec3 goal=new Vec3(pos[0]+.5,pos[1],pos[2]+.5);
        if(!in){
            Vec3 outside=outside(l,h);
            double d=s.distanceToSqr(h.doorX+.5,h.doorY,h.doorZ+.5);
            if(d>16 && s.distanceToSqr(outside)>2.25 && d>outside.distanceToSqr(h.doorX+.5,h.doorY,h.doorZ+.5))goal=outside;
        }
        s.throughDoor(goal,now+12);
        return true;
    }
    String state(ServerLevel l,List<FriendlySoldier> team,House h,boolean blocked){
        if(h==null)return "等待建筑数据";
        long count=team.stream().filter(s->sheltered(l,s,h)).count();
        String n=count+"/"+team.size();
        if(count>0 && SiegeInfantry.present(l,s->sheltered(l,s,h)))return "楼内争夺 "+n;
        if(blocked)return "入口受阻或已满 "+n;
        return (count==team.size()?"占领驻守 ":"正在进楼 ")+n;
    }
}
